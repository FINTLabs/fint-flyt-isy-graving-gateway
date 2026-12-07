# FINT Flyt ISY Graving Gateway

Receives cases and journal posts from ISY Graving, hands them to FINT Flyt through
[flyt-gateway-starter](https://github.com/FINTLabs/fint-flyt-gateway-starter), and calls ISY Graving back when an
instance is archived.
C4 diagrams are in [docs/architecture.md](docs/architecture.md).

## API

| Method | Path                                                             | Description                                                                               |
|--------|------------------------------------------------------------------|-------------------------------------------------------------------------------------------|
| `POST` | `/api/isygraving/instances/case`                                 | Receives a case, with a `callback` URL. `202 Accepted` when it is processed               |
| `POST` | `/api/isygraving/instances/journalpost`                          | Receives a journal post, with a `callback` URL. `202 Accepted` when it is processed       |
| `GET`  | `/api/isygraving/instances/{sourceApplicationInstanceId}/status` | Returns `archiveCaseId` and nullable `archiveCaseSystemId`. `404` if the instance is not archived yet |

The status endpoint returns `archiveCaseId` from history-service and looks up `archiveCaseSystemId` in archive-gateway.
The system ID is text when available and `null` when missing or when the archive lookup fails.

Only tokens from ISY Graving's NAM client are accepted (`novari.flyt.security.external`, source application
`ISY_GRAVING`). The client ID is read from `fint.flyt.isygraving.sso.client-id`, loaded from the secret
`fint-flyt-isygraving-oauth2-client`, which authorization-service owns.

Each overlay sets `server.servlet.context-path` to its prefix, for example `/beta/fintlabs-no`, and the ingress forwards
the full path. The paths above, and `novari.flyt.security.external.paths`, are inside that context path.

## Technology

Spring Boot 4.2, Jackson 3, Java 25 and Kotlin, with flyt-gateway-starter 6 (versions in `gradle/libs.versions.toml`).

The callback is stored in Postgres (`dispatch_context`, Flyway migrations in `src/main/resources/db/migration`). On
`instance-dispatched`, the gateway looks up the sak in archive-gateway (`/api/intern-klient/arkiv/saker`). The receipt
(`tenant`, `caseId`, `caseArchiveGuid`, `archiveCaseId` and `archiveCaseSystemId`, the sak's `systemId` as text or
`null` if the lookup fails) is stored in `dispatch_receipt` and sent with HTTP PUT to the callback URL, with the API key
from `NOVARI_FLYT_ISY_GRAVING_DISPATCH_API_KEY` in the header `NOVARI_FLYT_ISY_GRAVING_DISPATCH_API_KEY_HEADER` (default
`X-API-KEY`). Failed receipts are retried on a schedule. `novari.flyt.isy-graving.dispatch.enabled=false` turns this off.

Swagger UI is at `/api/isygraving/instances/swagger-ui`. It lies under `/api`, where flyt-security-starter only allows
exact public paths, so each file the UI loads is listed in `novari.flyt.security.public-paths`.
`IsyGravingApplicationTest` fails if a springdoc upgrade needs another.

## Running Locally

Start Kafka on `localhost:9092` with `docker compose up -d` (`--profile tools` adds Kafdrop on http://localhost:19000),
then run `./gradlew bootRun --args='--spring.profiles.active=local-staging'`.

- Calls need a token from ISY Graving's NAM client, and `fint.flyt.isygraving.sso.client-id` set to that client ID.
- The status endpoint asks `fint-flyt-history-service` on `http://localhost:8083`. Set `novari.flyt.archive-gateway-url`
  to the archive gateway's base URL to resolve `archiveCaseSystemId` locally.
- `docker compose up -d` also starts Postgres on `localhost:5442`. `local-staging` turns the dispatch off.
- The gateway calls FLYT services with `fint-flyt-authorization-oauth2-client` and file-service with
  `fint-flyt-file-oauth2-client`, so set `FINT_FLYT_AUTHORIZATION_SSO_CLIENT_ID`,
  `FINT_FLYT_AUTHORIZATION_SSO_CLIENT_SECRET`, `FINT_SSO_CLIENT_ID` and `FINT_SSO_CLIENT_SECRET` from a beta namespace.

`./gradlew check` runs the tests and ktlint.

## Dependency Locking

The build uses [Gradle dependency locking](https://docs.gradle.org/current/userguide/dependency_locking.html), so every build resolves exactly the same direct and transitive versions. The locked versions live in the committed `gradle.lockfile` files. A pull request therefore shows every transitive version change it causes. Gradle plugins are not locked, because Dependabot only updates `gradle.lockfile`; their versions are pinned in `gradle/libs.versions.toml` instead.

**Automatic (Dependabot):** Dependabot updates the lockfiles in its own pull requests, so no manual step is needed. If two Dependabot pull requests conflict in a lockfile, Dependabot rebases the remaining one after the first is merged. If it does not, comment `@dependabot recreate` on the pull request.

**Manual:** Any change you make by hand that affects dependency resolution requires regenerating the lockfiles. That covers versions, constraints, and adding or removing a dependency:

```bash
./gradlew dependencies --write-locks
```

Commit the updated lockfiles together with the change. If you forget, the build fails both locally and in CI with an error saying the resolved version "is not part of the dependency lock state".
