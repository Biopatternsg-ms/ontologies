# Quickstart Validation Guide: MeSH Ontology Resolution via MESH Identifier and JSON Integration

**Feature**: `006-mesh-identifier-json-refactor`
**Date**: 2026-12-18

## Prerequisites

- JDK 21 installed and active (`java -version`).
- Maven wrapper (`./mvnw`) executable from repository root `services/ontologies`.
- See [data-model.md](data-model.md), [rest-mesh-intake.md](contracts/rest-mesh-intake.md), and [ncbi-eutilities-json.md](contracts/ncbi-eutilities-json.md) for schemas and contracts.

## 1. Compile Verification

```bash
./mvnw clean compile
```

**Expected outcome**: Zero compilation errors; `target/classes` refreshed with updated domain models, use cases, JSON DTOs, HTTP client, and mappers, with `DoctypeRemovalFilter` removed.

## 2. Targeted Unit & Deserialization Tests

Run the unit tests covering `MESH:` identifier extraction, JSON deserialization, mapper bidirectional `meshUi` handling, and both MeSH use cases:

```bash
./mvnw test -Dtest=MeshIdentifierResolverTest,ESearchResultTest,ESummaryResultTest,QueryMeshImplTest,MeshTermMapperTest,OntologyRequestMapperTest,BuildMeshOntologyTreeUseCaseTest,SendBiologicalObjectToQueueUseCaseTest,MeshOntologyControllerTest
```

**Expected scenarios verified**:
1. **Valid `MESH:<code>` extraction**: `["HGNC:11998", "MESH:D002784"]` → `"D002784"`, case-insensitive `"mesh:C553219"` → `"C553219"`, malformed `"MESH:"` / `"MESH:   "` skipped, missing/null → empty.
2. **NCBI JSON parsing**: `esearch.fcgi` extracts `esearchresult.idlist`; `esummary.fcgi` resolves dynamic `result.<uid>`, extracts `ds_meshterms`, deduplicates numeric `ds_idxlinks[*].parent` as `String` (ignoring null/`0`), extracts `ds_meshui`, and handles empty `ds_idxlinks` (e.g., Supplemental Concept Records `C...`) cleanly.
3. **Tree-building idempotency & persistence**:
   - Aborts without calling NCBI when no valid `MESH:<code>` is present.
   - Reuses existing local `meshUi` record (updates `meshId` in `biologicalObjectsService`, skips NCBI).
   - Aborts safely when `esearch` returns empty `idlist`.
   - Reuses existing local `meshId` record without duplicating.
   - Persists root term and all missing ancestors with `meshUi`, skipping already-persisted ancestors.
4. **Early intake filtering**: `SendBiologicalObjectToQueueUseCase` rejects objects without valid `MESH:<code>` or already stored by `meshUi` before enqueuing to RabbitMQ.
5. **Backward compatibility**: `BuildMeshTreeRequest` without `identifiers`/`hgncId`/`uniprotId` deserializes and maps safely without NPE.

## 3. Architectural & Documentation Governance Gates

```bash
./mvnw test -Dtest=ArchitectureLayerTest,DocumentationGovernanceTest
```

**Expected outcome**:
- All ArchUnit hexagonal boundary, framework-isolation, static-mapper, constructor-injection, and naming convention rules pass.
- `DocumentationGovernanceTest` confirms `.agents/use_cases/BuildMeshOntologyTreeUseCase.md`, `.agents/use_cases/SendBiologicalObjectToQueueUseCase.md`, `.agents/use_cases/README.md`, and `.agents/architecture.md` are present, valid (with Mermaid `sequenceDiagram`), and synchronized.

## 4. Full Regression Suite

```bash
./mvnw test
```

**Expected outcome**: All unit, controller, architecture, and documentation governance tests pass with zero failures or errors.
