# Research & Technical Decisions: MeSH Ontology Resolution via MESH Identifier and JSON Integration

**Feature**: `006-mesh-identifier-json-refactor`
**Date**: 2026-12-18

## 1. `MESH:` Identifier Extraction Utility Placement

- **Decision**: Create a pure, stateless `public final` utility class `MeshIdentifierResolver` in `com.biopatternsg.application.services` with `private MeshIdentifierResolver()` and `public static Optional<String> extractMeshUi(BiologicalObject biologicalObject)`.
- **Rationale**: Mirrors the existing `BiologicalObjectNameResolver` pattern in `com.biopatternsg.application.services`, keeps `application.usecase.*` decoupled from `application.services.impl.*` (ArchUnit rule `useCasesShouldNotDependOnServiceImplementationsTest`), avoids CDI boilerplate for a pure deterministic function, and allows shared reuse across `BuildMeshOntologyTreeUseCase` and `SendBiologicalObjectToQueueUseCase`.
- **Alternatives considered**:
  - Adding an `@ApplicationScoped` service + interface in `application.services.impl`: Rejected as over-engineering for a pure, dependency-free string parser; also inconsistent with `BiologicalObjectNameResolver`.
  - Putting extraction logic inside `BiologicalObject` domain model: Viable, but placing it in `application.services` matches `BiologicalObjectNameResolver` and keeps `BiologicalObject` as a pure data carrier.

## 2. Dynamic JSON Deserialization for NCBI `esummary.fcgi`

- **Decision**: Use Jackson `@JsonIgnoreProperties(ignoreUnknown = true)` DTOs in `com.biopatternsg.infrastructure.external_services.dto.mesh`:
  - `ESearchResult` (Java `record` with `@JsonProperty("esearchresult") ESearchData esearchResult`, containing `List<String> idlist`).
  - `ESummaryResult` (Java `record` or final DTO with `@JsonProperty("result") Map<String, JsonNode> result` or `JsonNode result`) plus a helper/nested record `MeshSummaryRecord` (`ds_meshterms`, `ds_idxlinks`, `ds_meshui`) decoded from `result.get(meshTermId)` (or via `@JsonAnySetter` / `JsonNode` traversal). Using `JsonNode` inside `ESummaryResult` (e.g., `public record ESummaryResult(@JsonIgnoreProperties(ignoreUnknown = true) JsonNode result)` with clean helper methods extracting `ds_meshterms`, deduplicated non-zero `ds_idxlinks[*].parent` as `String`, and `ds_meshui`) cleanly handles:
    1. Coexistence of `"uids": [...]` (array) and `"<uid>": { ... }` (object) under `"result"`.
    2. Numeric `parent` values (`long`/`int`) in `ds_idxlinks`, converting safely via `asText()` while filtering out null/zero/blank values.
    3. Missing or null `ds_idxlinks` / `ds_meshterms` (common in Supplemental Concept Records `C...`).
- **Rationale**: `quarkus-rest-client-jackson` and Jackson `JsonNode` are already in `pom.xml`. Using `JsonNode` for the dynamic `"result"` map eliminates fragile custom deserializers while keeping DTOs immutable, null-safe, and easy to unit test directly with `ObjectMapper`.
- **Alternatives considered**:
  - `Map<String, Object>` with manual casting: Error-prone and verbose for nested lists/numbers.
  - Custom Jackson `JsonDeserializer<ESummaryResult>`: Unnecessary boilerplate compared to `JsonNode` lookup by dynamic `uid` key.
  - Keeping JAXB/XML: Explicitly rejected by requirements due to `DoctypeRemovalFilter` workaround, `org.w3c.dom.Element` parsing, and missing `ds_meshui`.

## 3. NCBI `MeshOntologyHttpClient` Signature & Media Type

- **Decision**: Update `MeshOntologyHttpClient` to:
  - Remove `@RegisterProvider(DoctypeRemovalFilter.class)` and delete `DoctypeRemovalFilter.java` (verified no other references exist in `src/`).
  - Use `@Produces(MediaType.APPLICATION_JSON)` and `@Consumes(MediaType.APPLICATION_JSON)` on both endpoints.
  - `search(@QueryParam("db") String db, @QueryParam("term") String term, @QueryParam("retmode") String retmode, @QueryParam("retmax") int retmax, @QueryParam("tool") String tool)` (passing `db="mesh"`, `term=meshUi`, `retmode="json"`, `retmax=1`, `tool="biomed3"`).
  - `summary(@QueryParam("db") String db, @QueryParam("id") String id, @QueryParam("retmode") String retmode)` (passing `db="mesh"`, `id=meshTermId`, `retmode="json"`).
- **Rationale**: Setting `retmode=json` matches NCBI E-utilities JSON specification (`version 0.3`). Keeping `retmax=1` and `tool="biomed3"` preserves NCBI API etiquette while minimizing payload size for exact `meshUi` lookups. Note: `MeshOntologyHttpClient` is an outbound HTTP client interface, not a Use Case/Adapter/Service, and its `search` method already had 4 parameters; `QueryMeshImpl` methods remain at 1 parameter each (well within the max-3-parameters rule).
- **Alternatives considered**:
  - Passing `retmode=json` hardcoded in `@Path`: Less clean than explicit `@QueryParam("retmode")` in MicroProfile REST Client.

## 4. `MeshOntologyExternalPort` and `MeshOntologyService` Port Signatures

- **Decision**: Keep `List<String> getTermIds(String meshUi)` and `SummaryMesh getSummarySynonyms(String meshTermId)` on `MeshOntologyExternalPort`, `QueryMesh`, and `MeshOntologyService` (updating parameter naming from `biologicalObjectName` to `meshUi` for clarity), and take the first non-blank UID in `BuildMeshOntologyTreeUseCase`.
- **Rationale**: Preserves backward compatibility with `MeshAdapter` and existing test mocks while cleanly supporting the exact-ID JSON search flow (`retmax=1`, taking `meshTermIds.getFirst()`).
- **Alternatives considered**:
  - Changing return type to `Optional<String> findMeshUid(String meshUi)`: Would require touching more intermediate signatures with no functional gain over taking the first element of `idlist`.

## 5. Idempotency Order in `BuildMeshOntologyTreeUseCase` and `SendBiologicalObjectToQueueUseCase`

- **Decision**:
  - **`SendBiologicalObjectToQueueUseCase`**:
    1. Reject `null` `BiologicalObject`.
    2. Extract `meshUi` via `MeshIdentifierResolver.extractMeshUi(biologicalObject)`; if empty, log sanitized warning and return (do not enqueue).
    3. Check `meshOntologyRepository.findByMeshUi(meshUi)` first; if present, log sanitized info and return.
    4. Also keep existing fallback checks (`effectiveName` / `synonyms` if present) so existing deduplication behavior is preserved without rejecting valid `MESH:` objects that happen to lack a symbol/name if `meshUi` is present? Wait — let's check: `SendBiologicalObjectToQueueUseCase` currently checks `effectiveName` and returns if empty. Should a `BiologicalObject` with a valid `MESH:<code>` still require `effectiveName`, or only check `findByName` when `effectiveName` is present?
       - In `BuildMeshOntologyTreeUseCase`, `requirement.md` states: `name = nombre efectivo del objeto biológico (o primer término de ds_meshterms / uid como fallback)`. That explicitly means `effectiveName` is now OPTIONAL when a valid `MESH:<code>` is present!
       - Therefore, in `SendBiologicalObjectToQueueUseCase`: validate `extractMeshUi` (mandatory — abort if missing), check `findByMeshUi(meshUi)` (abort if already stored), and if `effectiveName` is present check `findByName(effectiveName)` and if `synonyms` are present check `findBySynonyms(synonyms)` before dispatching to RabbitMQ.
  - **`BuildMeshOntologyTreeUseCase`**:
    1. Reject `null` `BiologicalObject`.
    2. Extract `meshUi` via `MeshIdentifierResolver.extractMeshUi(biologicalObject)`; if empty, log sanitized warning with `biologicalObject.getId()` and abort immediately.
    3. Check `meshOntologyRepository.findByMeshUi(meshUi)`: if present, log sanitized info, call `biologicalObjectsService.updateMeshId(biologicalObject.getId(), existing.getMeshId())`, and return without calling NCBI.
    4. Query `meshOntologyService.getMeshTermIds(meshUi)`. If empty, log sanitized info and abort.
    5. Take first UID (`uid = meshTermIds.getFirst()`). Check `meshOntologyRepository.findByMeshId(uid)`: if present, call `biologicalObjectsService.updateMeshId(biologicalObject.getId(), uid)` and return without duplicating.
    6. Otherwise, query `meshOntologyService.getSummarySynonyms(uid)`, build root `MeshInfo` with:
       - `meshId = uid`
       - `meshUi = (summary.getMeshUi() != null && !summary.getMeshUi().isBlank()) ? summary.getMeshUi() : extractedMeshUi`
       - `name` = `effectiveName` if present, else first element of `ds_meshterms`, else `uid`
       - `synonyms` = `ds_meshterms` list (or `List.of()`)
       - `parents` = deduplicated parent UIDs list (or `List.of()`)
    7. Save root `MeshInfo`, call `biologicalObjectsService.updateMeshId(biologicalObject.getId(), uid)`, and run `saveAncestorTree(rootMeshInfo)` (which also populates `.meshUi(summary.getMeshUi())` for every ancestor).
    8. Remove `findFirstMatchTerm(...)` and `containSynonym(...)`.
- **Rationale**: Fully aligns with `spec.md` (FR-002 through FR-012) and `requirement.md` Section 4.2, ensures biological objects with a valid `MESH:` identifier work even if `name`/`symbol` are absent (using `ds_meshterms` / `uid` fallback), and avoids leaving downstream biological objects unlinked when a MeSH term already exists locally.

## 6. JAXB Dependencies in `pom.xml`

- **Decision**: Retain `quarkus-rest-jaxb` and `quarkus-rest-client-jaxb` in `pom.xml` without removal in this feature.
- **Rationale**: Consistent with `spec.md` Assumptions ("Shared XML-binding dependencies are only removed if no other module or component in the service references them") and avoids risk of breaking Quarkus extension/test classpath expectations while `DoctypeRemovalFilter.java` and all JAXB annotations in `src/main/java` are cleanly removed.
