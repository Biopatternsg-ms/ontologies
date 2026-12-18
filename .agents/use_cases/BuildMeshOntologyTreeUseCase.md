# BuildMeshOntologyTreeUseCase

## 1. Business Problem and Purpose
To support accurate hierarchical classification and semantic analysis of biological objects using Medical Subject Headings (MeSH), the system resolves each biological object exclusively through its explicit `MESH:<code>` identifier, queries NCBI E-utilities in JSON format (`retmode=json`), persists the resolved root node and its complete ancestor chain with official `meshUi` identifiers in MongoDB (`mesh_ontology`), and links the resolved numeric `meshId` back to the biological object in `search-biological-objects`.

## 2. Contracts
- **Inbound Port:** `com.biopatternsg.domain.port.in.BuildMeshOntologyTree`
  - `void execute(BiologicalObject biologicalObject)`
- **Outbound Ports:**
  - `com.biopatternsg.domain.port.out.repositories.MeshOntologyRepository`
    - `void save(MeshInfo meshInfo)`
    - `Optional<MeshInfo> findByMeshUi(String meshUi)`
    - `Optional<MeshInfo> findByMeshId(String meshId)`
- **Application Services & Pure Resolvers:**
  - `com.biopatternsg.application.services.MeshIdentifierResolver`
    - `Optional<String> extractMeshUi(BiologicalObject biologicalObject)`
  - `com.biopatternsg.application.services.BiologicalObjectNameResolver`
    - `Optional<String> resolveEffectiveName(BiologicalObject biologicalObject)`
  - `com.biopatternsg.application.services.MeshOntologyService`
    - `List<String> getMeshTermIds(String meshUi)`
    - `SummaryMesh getSummarySynonyms(String meshTermId)`
  - `com.biopatternsg.application.services.BiologicalObjectsService`
    - `void updateMeshId(String biologicalObjectId, String meshId)`
- **Delivery Adapter:** `MeshQueueConsumerRabbitImpl#consumer` (RabbitMQ `@Incoming("ncbi-in")`, `@Blocking`, queue `mesh-queue`).

## 3. Execution Flow
1. Guard against a `null` `BiologicalObject`.
2. Extract the official `meshUi` code from `biologicalObject.getIdentifiers()` via `MeshIdentifierResolver.extractMeshUi(biologicalObject)` (scanning trimmed entries for a case-insensitive `MESH:` prefix with a non-empty code). If absent, log a sanitized warning (`LogSanitizer.sanitize(...)`) and abort without contacting NCBI.
3. Check local idempotency by `meshUi` via `meshOntologyRepository.findByMeshUi(extractedMeshUi)`. If already stored, log the hit safely, call `biologicalObjectsService.updateMeshId(biologicalObject.getId(), existingMeshId)`, and return without calling NCBI.
4. Query NCBI `esearch.fcgi` in JSON format (`retmode=json`, `retmax=1`) via `meshOntologyService.getMeshTermIds(extractedMeshUi)` and take the first non-blank numeric UID (`uid`). If empty, log a sanitized info message and abort safely.
5. Check local idempotency by numeric `meshId` via `meshOntologyRepository.findByMeshId(uid)`. If already stored, notify `biologicalObjectsService.updateMeshId(biologicalObject.getId(), uid)` and return without duplicating.
6. Fetch the term summary from NCBI `esummary.fcgi` in JSON format (`retmode=json`) via `meshOntologyService.getSummarySynonyms(uid)`, extracting `ds_meshterms`, deduplicated non-zero numeric `ds_idxlinks[*].parent` IDs (as strings), and `ds_meshui`.
7. Build the root `MeshInfo` with `meshId = uid`, `meshUi` from summary (falling back to `extractedMeshUi` if blank/null), `name` from `BiologicalObjectNameResolver.resolveEffectiveName` (falling back to first synonym or `uid`), `synonyms`, and deduplicated `parents`.
8. Persist the root `MeshInfo` in `mesh_ontology` via `meshOntologyRepository.save(rootMeshInfo)`.
9. Notify `search-biological-objects` with the numeric `meshId` via `biologicalObjectsService.updateMeshId(biologicalObject.getId(), uid)`.
10. Push all deduplicated parent IDs onto an `ArrayDeque<String>` and iteratively persist missing ancestors:
    1. Pop `currentTermId`; if `meshOntologyRepository.findByMeshId(currentTermId)` already exists, skip it.
    2. Fetch `SummaryMesh` in JSON format via `meshOntologyService.getSummarySynonyms(currentTermId)`.
    3. Build ancestor `MeshInfo` with `meshId = currentTermId`, `meshUi = summary.getMeshUi()`, `name` from the first synonym (or `currentTermId` if empty), remaining `synonyms`, and deduplicated `parents`.
    4. Save the ancestor in `mesh_ontology` and push its parents onto the stack until empty.

## 4. Sequence Diagram
```mermaid
sequenceDiagram
    participant Q as MeshQueueConsumerRabbitImpl
    participant UC as BuildMeshOntologyTreeUseCase
    participant MR as MeshOntologyRepository
    participant MS as MeshOntologyService (NCBI JSON)
    participant BS as BiologicalObjectsService

    Q->>UC: execute(biologicalObject)
    alt null object or no valid MESH: identifier
        UC-->>Q: return (sanitized warn log)
    else valid meshUi extracted
        UC->>MR: findByMeshUi(meshUi)
        MR-->>UC: Optional<MeshInfo>
        alt already exists by meshUi
            UC->>BS: updateMeshId(biologicalObject.id, existing.meshId)
            BS-->>UC: void
        else not found by meshUi
            UC->>MS: getMeshTermIds(meshUi) [esearch JSON]
            MS-->>UC: List<String> idlist
            alt idlist empty
                UC-->>Q: return (sanitized info log)
            else uid resolved
                UC->>MR: findByMeshId(uid)
                MR-->>UC: Optional<MeshInfo>
                alt already exists by meshId
                    UC->>BS: updateMeshId(biologicalObject.id, uid)
                    BS-->>UC: void
                else new uid
                    UC->>MS: getSummarySynonyms(uid) [esummary JSON]
                    MS-->>UC: SummaryMesh (meshUi, parents, meshSynonyms)
                    UC->>MR: save(rootMeshInfo with meshUi)
                    MR-->>UC: void
                    UC->>BS: updateMeshId(biologicalObject.id, uid)
                    BS-->>UC: void
                    loop while ancestor deque not empty
                        UC->>MR: findByMeshId(currentTermId)
                        MR-->>UC: Optional<MeshInfo>
                        opt not saved yet
                            UC->>MS: getSummarySynonyms(currentTermId) [esummary JSON]
                            MS-->>UC: SummaryMesh (meshUi, parents, meshSynonyms)
                            UC->>MR: save(ancestorMeshInfo with meshUi)
                            MR-->>UC: void
                        end
                    end
                end
            end
        end
    end
```

## 5. Exceptions, Caching, and Failure Scenarios
- **Missing / Malformed `MESH:` Identifier:** Null objects, empty `identifiers`, or malformed entries (`"MESH:"`, `"MESH:   "`) abort safely with a `LogSanitizer`-protected warning and zero NCBI calls.
- **Idempotency & Incremental Tree Caching:** Pre-checks by `meshUi` and `meshId` avoid redundant NCBI calls and duplicate MongoDB documents. During upward traversal, any ancestor already persisted by `meshId` is skipped, preventing cycles and duplicate lookups.
- **Supplemental Concept Records (`C...`):** Missing or empty `ds_idxlinks` / `ds_meshterms` arrays in `esummary.fcgi` JSON are normalized to empty collections without `NullPointerException`.
- **Rate Limiting & Log Injection Protection (CWE-117):** `QueryMeshImpl` applies a 500 ms delay before NCBI JSON calls (preserving thread interruption status). All external values logged (`id`, `meshUi`, `uid`) are sanitized via `LogSanitizer.sanitize(...)`. Any unhandled exception is caught and logged inside `MeshQueueConsumerRabbitImpl#consumer`.
