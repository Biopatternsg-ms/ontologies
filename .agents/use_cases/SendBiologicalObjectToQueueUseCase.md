# SendBiologicalObjectToQueueUseCase

## 1. Business Problem and Purpose
Constructing MeSH ontology trees requires rate-limited JSON calls against NCBI E-utilities, which would block HTTP callers if executed synchronously. This use case acts as the ingestion gatekeeper: it validates that an incoming `BiologicalObject` carries a valid `MESH:<code>` identifier, checks whether the corresponding MeSH term is already stored in `mesh_ontology` (by `meshUi`, effective `name`, or `synonyms`), and enqueues only eligible unseen objects to RabbitMQ for asynchronous tree construction.

## 2. Contracts
- **Inbound Port:** `com.biopatternsg.domain.port.in.SendBiologicalObjectToQueue`
  - `void execute(BiologicalObject biologicalObject)`
- **Outbound Ports:**
  - `com.biopatternsg.domain.port.out.repositories.MeshOntologyRepository`
    - `Optional<MeshInfo> findByMeshUi(String meshUi)`
    - `Optional<MeshInfo> findByName(String name)`
    - `Optional<MeshInfo> findBySynonyms(List<String> synonyms)`
  - `com.biopatternsg.domain.port.out.producers.MeshQueueSender`
    - `void senderBiologicalObject(BiologicalObject biologicalObject)`
  - `com.biopatternsg.domain.port.out.repositories.BiologicalObjectsRepository`
    - `void updateMeshId(String biologicalObjectId, String meshId)`
- **Application Services & Pure Resolvers:**
  - `com.biopatternsg.application.services.MeshIdentifierResolver`
  - `com.biopatternsg.application.services.BiologicalObjectNameResolver`
- **Delivery Adapter:** `MeshOntologyController#buildTreeMesh` (`POST /mesh-ontology/mesh`, accepting optional `hgncId`, `uniprotId`, and `identifiers`, executed asynchronously via `CompletableFuture.runAsync(...)` with `202 Accepted`).

## 3. Execution Flow
1. Guard against a `null` `BiologicalObject`; if `null`, log a warning and return early.
2. Extract `meshUi` from `biologicalObject.getIdentifiers()` via `MeshIdentifierResolver.extractMeshUi(biologicalObject)`. If no valid `MESH:<code>` entry exists, log a sanitized warning (`LogSanitizer.sanitize(...)`) and skip queue dispatch.
3. Check local existence in `mesh_ontology` by `meshUi` via `meshOntologyRepository.findByMeshUi(meshUi)`. If present, log a sanitized message, notify `search-biological-objects` with the existing `meshId` via `biologicalObjectsRepository.updateMeshId(biologicalObject.getId(), existingMeshId)` (supporting multiple biological objects sharing the same MeSH node/category), and return early without enqueuing.
4. If an effective name is resolved via `BiologicalObjectNameResolver.resolveEffectiveName(biologicalObject)`, check `meshOntologyRepository.findByName(effectiveName)`; if present, log safely and return early.
5. If `synonyms` is non-empty, check `meshOntologyRepository.findBySynonyms(biologicalObject.getSynonyms())`; if present, log safely and return early.
6. Otherwise, publish the `BiologicalObject` (preserving `identifiers`, `hgncId`, and `uniprotId`) to RabbitMQ via `meshRabbitSender.senderBiologicalObject(biologicalObject)` (`ncbi-out` -> `exchange-ncbi` / `mesh-queue`).

## 4. Sequence Diagram
```mermaid
sequenceDiagram
    participant C as MeshOntologyController
    participant UC as SendBiologicalObjectToQueueUseCase
    participant R as MeshOntologyRepository
    participant BR as BiologicalObjectsRepository
    participant Q as MeshQueueSender (RabbitMQ)

    C->>UC: execute(biologicalObject) [async]
    alt biologicalObject is null or no valid MESH: identifier
        UC-->>C: return (sanitized warn log)
    else valid meshUi extracted
        UC->>R: findByMeshUi(meshUi)
        R-->>UC: Optional<MeshInfo>
        alt already exists by meshUi
            UC->>BR: updateMeshId(biologicalObject.id, existing.meshId)
            BR-->>UC: void
            UC-->>C: return (sanitized info log)
        else not found by meshUi
            opt effective name present
                UC->>R: findByName(effectiveName)
                R-->>UC: Optional<MeshInfo>
            end
            opt not found by name and synonyms present
                UC->>R: findBySynonyms(synonyms)
                R-->>UC: Optional<MeshInfo>
            end
            alt already exists by name or synonyms
                UC-->>C: return (sanitized info log)
            else unseen biological object
                UC->>Q: senderBiologicalObject(biologicalObject)
                Q-->>UC: void
                UC-->>C: void
            end
        end
    end
```

## 5. Exceptions, Caching, and Failure Scenarios
- **Missing / Malformed `MESH:` Identifier Protection:** Null payloads or objects lacking a valid `MESH:<code>` identifier are rejected at intake with a sanitized warning log, avoiding unnecessary RabbitMQ traffic and background aborts.
- **Deduplication / Idempotency:** Existing MeSH records matched by `meshUi`, `name`, or `synonyms` prevent redundant RabbitMQ messages and NCBI calls.
- **Backward Compatibility:** Incoming REST payloads omitting `identifiers`, `hgncId`, or `uniprotId` deserialize cleanly (with `identifiers` normalized to an empty list) and are skipped safely without throwing exceptions.
- **Messaging Failures:** Any RabbitMQ emission error thrown by `MeshQueueSenderRabbitAdapter` is rethrown and caught/logged by the async worker in `MeshOntologyController#buildTreeMesh`.
