# Architecture

The ISY Graving gateway receives instances and versioned metadata from ISY Graving. It hands instances to FINT Flyt through
[flyt-gateway-starter](https://github.com/FINTLabs/fint-flyt-gateway-starter), which does the processing; see its
[architecture](https://github.com/FINTLabs/fint-flyt-gateway-starter/blob/main/docs/architecture.md). It registers metadata
synchronously in `fint-flyt-intgr-conf-service`. Blue is the gateway, turquoise is other systems.

## C4 level 1: System context

```mermaid
C4Context
    title ISY Graving gateway

    System_Ext(source, "ISY Graving", "Sends instances and metadata.")
    System_Ext(nam, "NAM", "OAuth2 tokens.")
    System(gateway, "fint-flyt-isy-graving-gateway", "Maps ISY Graving instances to Flyt.")
    System_Ext(kafka, "Kafka", "Instance, dispatch and error events.")
    System_Ext(flyt, "FLYT services", "intgr-conf, file-service, history-service.")

    Rel(source, nam, "Fetches token")
    Rel(source, gateway, "HTTP")
    Rel(gateway, nam, "Validates, fetches token")
    Rel(gateway, kafka, "Publishes, consumes")
    Rel(gateway, flyt, "HTTP")

    UpdateRelStyle(source, nam, $textColor="#3B82F6", $lineColor="#3B82F6", $offsetX="-35", $offsetY="-30")
    UpdateRelStyle(source, gateway, $textColor="#3B82F6", $lineColor="#3B82F6", $offsetX="10")
    UpdateRelStyle(gateway, nam, $textColor="#3B82F6", $lineColor="#3B82F6", $offsetX="20")
    UpdateRelStyle(gateway, kafka, $textColor="#3B82F6", $lineColor="#3B82F6", $offsetX="-35", $offsetY="-30")
    UpdateRelStyle(gateway, flyt, $textColor="#3B82F6", $lineColor="#3B82F6", $offsetX="10")
    UpdateElementStyle(gateway, $bgColor="#93C5FD", $fontColor="#1F2937", $borderColor="#3B82F6")
    UpdateElementStyle(source, $bgColor="#A5F3FC", $fontColor="#1F2937", $borderColor="#06B6D4")
    UpdateElementStyle(nam, $bgColor="#A5F3FC", $fontColor="#1F2937", $borderColor="#06B6D4")
    UpdateElementStyle(kafka, $bgColor="#A5F3FC", $fontColor="#1F2937", $borderColor="#06B6D4")
    UpdateElementStyle(flyt, $bgColor="#A5F3FC", $fontColor="#1F2937", $borderColor="#06B6D4")
    UpdateLayoutConfig($c4ShapeInRow="2", $c4BoundaryInRow="1")
```

- **Security:** flyt-security-starter only lets ISY Graving's NAM client reach `/api/isygraving/**` (`novari.flyt.security.external`,
  source application `ISY_GRAVING`). The client ID comes from the secret `fint-flyt-isygraving-oauth2-client`, which
  authorization-service owns. Internal calls use NAM client credentials.

## C4 level 3: Components

```mermaid
C4Component
    title Components of the ISY Graving gateway

    Component_Ext(source, "ISY Graving", "HTTP client", "Instances, status and metadata.")
    Component(controller, "IsyGravingInstanceController", "Spring MVC", "Case and journal post, status.")
    Component(metadataController, "IsyGravingMetadataController", "Spring MVC", "Validates versioned case and journal post metadata.")
    Component(metadataClient, "MetadataRegistrationClient", "RestClient", "Registers metadata with internal OAuth2.")
    Component(dispatch, "CaseDispatchService", "Kafka listener, Postgres", "Calls ISY back when the instance is archived.")
    Component_Ext(processors, "InstanceProcessor", "flyt-gateway-starter", "Created in InstanceProcessorConfiguration. Validates, checks, publishes.")
    Component_Ext(intgrConf, "fint-flyt-intgr-conf-service", "HTTP", "Stores metadata for the current organization.")
    Component_Ext(services, "Kafka and services", "flyt-gateway-starter", "Events, files, history.")
    Component(mappers, "Case and JournalPost mapping", "Kotlin", "ISY Graving model to InstanceObject.")

    Rel(source, controller, "Posts")
    Rel(source, metadataController, "POST /api/isygraving/metadata")
    Rel(metadataController, metadataClient, "Registers metadata")
    Rel(metadataClient, intgrConf, "POST /api/intern-klient/metadata")
    Rel(controller, processors, "Delegates")
    Rel(processors, mappers, "Maps")
    Rel(services, dispatch, "instance-dispatched")
    Rel(dispatch, source, "PUT callback")
    Rel(processors, services, "Publishes")

    UpdateRelStyle(source, controller, $textColor="#3B82F6", $lineColor="#3B82F6", $offsetX="-35", $offsetY="-30")
    UpdateRelStyle(controller, processors, $textColor="#3B82F6", $lineColor="#3B82F6", $offsetX="10")
    UpdateRelStyle(processors, mappers, $textColor="#3B82F6", $lineColor="#3B82F6", $offsetX="20")
    UpdateRelStyle(services, dispatch, $textColor="#3B82F6", $lineColor="#3B82F6", $offsetX="-35", $offsetY="-30")
    UpdateRelStyle(dispatch, source, $textColor="#3B82F6", $lineColor="#3B82F6", $offsetX="10")
    UpdateRelStyle(processors, services, $textColor="#3B82F6", $lineColor="#3B82F6", $offsetX="20")
    UpdateElementStyle(controller, $bgColor="#93C5FD", $fontColor="#1F2937", $borderColor="#3B82F6")
    UpdateElementStyle(metadataController, $bgColor="#93C5FD", $fontColor="#1F2937", $borderColor="#3B82F6")
    UpdateElementStyle(metadataClient, $bgColor="#93C5FD", $fontColor="#1F2937", $borderColor="#3B82F6")
    UpdateElementStyle(mappers, $bgColor="#93C5FD", $fontColor="#1F2937", $borderColor="#3B82F6")
    UpdateElementStyle(dispatch, $bgColor="#93C5FD", $fontColor="#1F2937", $borderColor="#3B82F6")
    UpdateElementStyle(source, $bgColor="#A5F3FC", $fontColor="#1F2937", $borderColor="#06B6D4")
    UpdateElementStyle(processors, $bgColor="#A5F3FC", $fontColor="#1F2937", $borderColor="#06B6D4")
    UpdateElementStyle(services, $bgColor="#A5F3FC", $fontColor="#1F2937", $borderColor="#06B6D4")
    UpdateElementStyle(intgrConf, $bgColor="#A5F3FC", $fontColor="#1F2937", $borderColor="#06B6D4")
    UpdateLayoutConfig($c4ShapeInRow="2", $c4BoundaryInRow="1")
```

- **IsyGravingInstanceController:** `POST /api/isygraving/instances/case` and `.../journalpost` take an instance as JSON,
  with a `callback` URL. `GET .../{sourceApplicationInstanceId}/status` returns `archiveCaseId` from history-service
  and nullable `archiveCaseSystemId` from archive-gateway through `CaseStatusService`.
- **IsyGravingMetadataController:** `POST /api/isygraving/metadata` validates a complete version of the field definitions
  for `case` or `journalpost`. The gateway supplies the source application ID from its security configuration.
- **MetadataRegistrationClient:** posts to `/api/intern-klient/metadata` in `fint-flyt-intgr-conf-service` with the
  deployment's organization context and internal OAuth2 credentials. The gateway returns `202` after confirmed storage.
  A timed-out request can return `502` after storage, and a retry of that version can return `409`.
- **InstanceProcessorConfiguration:** creates one `InstanceProcessor` per type, with a fixed integration ID and the instance
  ID from the payload. The callback is stored in `dispatch_context` (Postgres) after mapping and before publishing. If
  that fails, the client gets 500 and the instance is not published. A rejected instance stores nothing.
- **CaseInstanceMappingService** and **JournalPostInstanceMappingService:** map the instances and store the documents
  through the `persistFile` callback.
- **CaseDispatchService:** `InstanceDispatchedListener` reads `instance-dispatched` with the group
  `fint-flyt-isy-graving-gateway`, 3 retries 10 seconds apart. The receipt (`tenant`, `caseId`, `caseArchiveGuid`,
  `archiveCaseId`) is stored in `dispatch_receipt` and sent with HTTP PUT to the callback URL, with the API key header.
  Failed receipts are retried on a schedule. `novari.flyt.isy-graving.dispatch.enabled=false` turns the dispatch off.
- **Swagger UI:** `/api/isygraving/instances/swagger-ui`, public through the exact routes in
  `novari.flyt.security.public-paths`.
