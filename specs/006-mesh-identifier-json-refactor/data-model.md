# Data Model: MeSH Ontology Resolution via MESH Identifier and JSON Integration

**Feature**: `006-mesh-identifier-json-refactor`
**Date**: 2026-12-18

## 1. Domain Models (`com.biopatternsg.domain.model.mesh.*` — Framework-Free)

### `BiologicalObject` (existing — verified fields)
- `id`: `String` — Unique identifier of the biological object in `search-biological-objects`.
- `name`: `String` — Optional display name.
- `symbol`: `String` — Optional gene/protein/compound symbol.
- `hgncId`: `String` — Optional HGNC cross-reference.
- `uniprotId`: `String` — Optional UniProt cross-reference.
- `synonyms`: `List<String>` — Optional list of biological synonyms.
- `identifiers`: `List<String>` — Optional list of prefixed external identifiers (e.g., `["HGNC:11998", "MESH:D002784", "UNIPROT:P04637"]`).
- **Validation Rules**:
  - Must have at least one trimmed entry in `identifiers` matching case-insensitive prefix `"MESH:"` with a non-empty code after `":"` to proceed with MeSH resolution.
  - Annotations: Lombok `@Data`, `@Builder`, `@NoArgsConstructor`, `@AllArgsConstructor` (explicit `toString()` via `@Data`, zero framework annotations).

### `MeshInfo` (updated)
- `meshId`: `String` — Numeric NCBI MeSH UID (e.g., `"68002784"`).
- `meshUi`: `String` *(NEW)* — Official MeSH Unique Identifier (e.g., `"D002784"`, `"C553219"`).
- `name`: `String` — Primary display name.
- `synonyms`: `List<String>` — MeSH terms / synonyms (never `null` when mapped; defaults to `List.of()`).
- `parents`: `List<String>` — Deduplicated list of parent numeric `meshId` values (defaults to `List.of()`).
- `categories`: `Map<String, Boolean>` — Cached category classification flags (defensively copied).
- **Annotations**: Lombok `@Builder`, `@Getter`, `@Setter`, `@ToString` (zero framework annotations).

### `SummaryMesh` (updated)
- `meshUi`: `String` *(NEW)* — Official MeSH UI extracted from `ds_meshui`.
- `parents`: `Set<String>` — Deduplicated parent numeric UIDs converted to `String` (empty set if absent).
- `meshSynonyms`: `Set<String>` — MeSH terms from `ds_meshterms` (empty set if absent).
- **Annotations**: Lombok `@Data`, `@Builder`, `@NoArgsConstructor`, `@AllArgsConstructor` (zero framework annotations).

## 2. Persistence Model (`com.biopatternsg.infrastructure.mongo.*`)

### `MeshTermCollection` (`collection = "mesh_ontology"`)
- `id`: `ObjectId` (inherited from `PanacheMongoEntity`)
- `meshId`: `String`
- `meshUi`: `String` *(NEW)*
- `name`: `String`
- `synonyms`: `List<String>`
- `parents`: `List<String>`
- `categories`: `Map<String, Boolean>`

**Repository Port Additions (`MeshOntologyRepository` / `MeshOntologyRepositoryAdapter`)**:
- `Optional<MeshInfo> findByMeshUi(String meshUi)`: Queries `{meshUi: ?1}` and maps via `MeshTermMapper::collectionToModel`.
- `MeshTermMapper`: Maps `meshUi` bidirectionally in `collectionToModel` and `modelToCollection`.

## 3. Infrastructure DTOs

### Inbound REST DTO (`com.biopatternsg.infrastructure.dtos.BuildMeshTreeRequest`)
Java `record` (all new fields optional in JSON for backward compatibility):
- `String id`
- `String name`
- `String symbol`
- `String hgncId` *(NEW)*
- `String uniprotId` *(NEW)*
- `List<String> synonyms`
- `List<String> identifiers` *(NEW)*

Mapped to `BiologicalObject` via static `OntologyRequestMapper.requestToModel(BuildMeshTreeRequest)` using null-safe `safeList(...)` for `synonyms` and `identifiers`.

### Outbound NCBI JSON DTOs (`com.biopatternsg.infrastructure.external_services.dto.mesh.*`)
1. **`ESearchResult`** (`@JsonIgnoreProperties(ignoreUnknown = true)`):
   - Maps top-level `esearchresult` object containing `List<String> idlist`.
   - Null-safe accessor returning `List<String>` (`List.of()` when absent).
2. **`ESummaryResult`** (`@JsonIgnoreProperties(ignoreUnknown = true)`):
   - Maps top-level `result` as Jackson `JsonNode`.
   - Extracts from dynamic node `result.path(meshTermId)`:
     - `ds_meshterms` → `Set<String>` (trimmed non-null/non-blank strings, preserving insertion order with `LinkedHashSet` so first term is deterministic).
     - `ds_idxlinks[*].parent` → `Set<String>` (deduplicated string representation of numeric/text `parent`, excluding null, blank, or `"0"`).
     - `ds_meshui` → `String` (null if missing/null).

## 4. State Transitions / Workflow Lifecycle

```text
[Incoming Request]
   │
   ├─(No valid MESH:<code>)──────────────► [Aborted at Intake (sanitized warn)]
   ├─(meshUi exists in mesh_ontology)────► [Skipped at Intake (sanitized info)]
   └─(Valid & new)───────────────────────► [Queued on mesh-queue (RabbitMQ)]
                                                │
                                                ▼
                                     [BuildMeshOntologyTreeUseCase]
                                                │
   ┌─(No valid MESH:<code>)─────────────────────┤► [Aborted (sanitized warn)]
   ├─(Found by meshUi in mesh_ontology)─────────┤► [Update biological-object meshId] ► [Done]
   ├─(NCBI esearch idlist empty)────────────────┤► [Aborted (sanitized info)]
   ├─(Found by uid in mesh_ontology)────────────┤► [Update biological-object meshId] ► [Done]
   └─(New uid)──────────────────────────────────┤► [NCBI esummary (JSON)]
                                                │► [Save root MeshInfo (with meshUi)]
                                                │► [Update biological-object meshId]
                                                │► [Iterative ancestor traversal (ArrayDeque)]
                                                │     ├─(Ancestor exists by meshId) ► [Skip]
                                                │     └─(Missing) ► [NCBI esummary (JSON) -> Save ancestor with meshUi -> Push parents]
                                                └► [Done]
```
