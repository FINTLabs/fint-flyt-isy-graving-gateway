# fint-flyt-isy-graving-gateway

Gateway service for ISY Graving instances in the Flyt ecosystem. It accepts case and journal post payloads, maps them into Flyt web instance objects (including file uploads), and handles callback dispatching when instances are processed.

## What this service does
- **Receive ISY Graving instances** over HTTP (case and journal post payloads).
- **Map incoming payloads** to Flyt web instance objects, persisting documents via the file service.
- **Track dispatch context** so the originating system can be called back when processing completes.
- **Dispatch callbacks** on `instance-dispatched` Kafka events with retry support.
- **Expose a status endpoint** for looking up archive case IDs.

## API
Base path is `EXTERNAL_API/isygraving/instances` (see `no.novari.flyt.webresourceserver.UrlPaths.EXTERNAL_API`).

### Swagger
Swagger UI and OpenAPI JSON are scoped to the ISY Graving base path:
- Swagger UI: `/api/isygraving/instances/swagger-ui`
- OpenAPI JSON: `/api/isygraving/instances/v3/api-docs`

You can override the base path with:
- `novari.flyt.isy-graving.swagger.base-path`
- or `novari.flyt.isy-graving.api.base-path` (default `/api/isygraving/instances`)

### GET `/{sourceApplicationInstanceId}/status`
Returns archive case status for a previously submitted case.

Response:
```json
{
  "archiveCaseId": "string"
}
```

### POST `/case`
Submit a case instance.

Body (all fields required):
```json
{
  "caseId": "string",
  "caseArchiveGuid": "string",
  "tenant": "string",
  "municipalityName": "string",
  "caseType": "string",
  "locationReference": "string",
  "caseDate": "string",
  "caseResponsible": "string",
  "status": "string",
  "callback": "string"
}
```

### POST `/journalpost`
Submit a journal post instance. A `mainDocument` must be present or the request is rejected with 400.

Body (all fields required):
```json
{
  "archiveCaseId": "string",
  "journalEntries": [
    {
      "municipalityName": "string",
      "caseType": "string",
      "locationReference": "string",
      "date": "string",
      "documentType": "string",
      "caseHandler": "string",
      "recipients": [
        {
          "name": "string",
          "address": "string",
          "postalCode": "string",
          "organizationNumber": "string"
        }
      ],
      "documents": [
        {
          "title": "string",
          "fileName": "string",
          "mainDocument": true,
          "lastModified": "string",
          "status": "string",
          "mediaType": "string",
          "documentBase64": "string"
        }
      ]
    }
  ],
  "tenant": "string",
  "caseId": "string",
  "caseArchiveGuid": "string",
  "municipalityName": "string",
  "caseType": "string",
  "locationReference": "string",
  "caseDate": "string",
  "caseResponsible": "string",
  "status": "string",
  "callback": "string"
}
```

Notes:
- Only the first `journalEntries` element is mapped into the outgoing instance object.
- The `mainDocument` is uploaded first; remaining documents are treated as attachments.

## Dispatch flow
1. Incoming instances are processed via the Flyt web instance gateway.
2. Dispatch context is stored in Postgres (`dispatch_context`).
3. When `instance-dispatched` Kafka events arrive, the service:
   - looks up the case in the archive gateway and sends `systemId.identifikatorverdi` as text, using `null` if the lookup fails, the ID is missing or blank, or it is a negative integer,
   - builds the callback payload for cases and journal posts with `tenant`, `caseId`, `caseArchiveGuid`, `archiveCaseId`, and nullable `archiveCaseSystemId`,
   - sends it to the provided `callback` URL via HTTP PUT,
   - removes the receipt on success and retries failed receipts on a schedule.

## Data model
Flyway migrations live in `src/main/resources/db/migration`.

Tables created in `V1__init.sql`:
- `dispatch_context`: temporary storage for callback details.
- `dispatch_receipt`: retry queue for failed callbacks.

## Configuration
Key configuration is in `src/main/resources`:
- `application.yaml`: base settings and profile includes.
- `application-flyt-web-resource-server.yaml`: external API security, authorized source application IDs.
- `application-flyt-dispatch-web-client.yaml`: dispatch API key header/value.
- `application-flyt-file-web-client.yaml`: OAuth client for file service.
- `application-flyt-authorization-client.yaml`: registrations for intgr-conf-service, history-service, archive-gateway and
  authorization-service with the shared `fint-flyt-authorization-oauth2-client`.
- `application-flyt-postgres.yaml`: datasource and Flyway.
- `application-local-staging.yaml`: local developer defaults (ports, Kafka, Postgres).

Common environment variables:
- `fint.database.url`, `fint.database.username`, `fint.database.password`
- `fint.sso.client-id`, `fint.sso.client-secret`
- `fint.flyt.authorization.sso.client-id`, `fint.flyt.authorization.sso.client-secret`
- `NOVARI_FLYT_ISY_GRAVING_DISPATCH_API_KEY`
- `NOVARI_FLYT_ISY_GRAVING_DISPATCH_API_KEY_HEADER` (defaults to `X-API-KEY`)
- `novari.flyt.isy-graving.dispatch.enabled` (defaults to `true`, disabled in `local-staging`)
- `novari.flyt.archive-gateway-url` (defaults to `http://fint-flyt-archive-gateway:8080` with the current servlet context path)

## Local development
1. Start Postgres (localhost:5442) and Kafka (localhost:9092):
   ```bash
   docker compose up -d
   ```
   Add `--profile tools` to also start Kafdrop on http://localhost:19000. Kafka topics and the database are empty on every start.
2. Run the app with the local profile:
   ```bash
   ./gradlew bootRun --args='--spring.profiles.active=local-staging'
   ```

## Build and test
```bash
./gradlew build
```

## Deployment
Kustomize overlays live in `kustomize/`. The `scripts/generate-overlay.sh` script renders overlay `kustomization.yaml` files from templates for supported environments.

## Dependency Locking

The build uses [Gradle dependency locking](https://docs.gradle.org/current/userguide/dependency_locking.html), so every build resolves exactly the same direct and transitive versions. The locked versions live in the committed `gradle.lockfile` files. A pull request therefore shows every transitive version change it causes. Gradle plugins are not locked, because Dependabot only updates `gradle.lockfile`; their versions are pinned in the `plugins` block instead.

**Automatic (Dependabot):** Dependabot updates the lockfiles in its own pull requests, so no manual step is needed. If two Dependabot pull requests conflict in a lockfile, Dependabot rebases the remaining one after the first is merged. If it does not, comment `@dependabot recreate` on the pull request.

**Manual:** Any change you make by hand that affects dependency resolution requires regenerating the lockfiles. That covers versions, `extra[...]` properties, constraints, and adding or removing a dependency:

```bash
./gradlew dependencies --write-locks
```

Commit the updated lockfiles together with the change. If you forget, the build fails both locally and in CI with an error saying the resolved version "is not part of the dependency lock state".
