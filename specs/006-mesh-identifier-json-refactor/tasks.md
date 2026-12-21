# Tasks: MeSH Ontology Resolution via MESH Identifier and JSON Integration

**Input**: Design documents from `/specs/006-mesh-identifier-json-refactor/`
**Prerequisites**: `plan.md`, `spec.md`, `research.md`, `data-model.md`, `contracts/rest-mesh-intake.md`, `contracts/ncbi-eutilities-json.md`, `quickstart.md`

**Tests**: Included as explicitly required by `spec.md` (SC-004) and `quickstart.md`.

**Organization**: Tasks are grouped by user story to enable independent implementation and testing of each story.

## Format: `[ID] [P?] [Story] Description`

- **[P]**: Can run in parallel (different files, no dependencies)
- **[Story]**: Which user story this task belongs to (`US1`, `US2`, `US3`)
- Include exact file paths in descriptions

---

## Phase 1: Setup (Baseline Verification)

**Purpose**: Confirm clean baseline build before refactoring

- [X] T001 Verify baseline compilation and test health by running `./mvnw clean compile` in repository root `services/ontologies`

---

## Phase 2: Foundational (Blocking Prerequisites)

**Purpose**: Shared domain model additions (`meshUi`), repository port/adapter lookup (`findByMeshUi`), persistence mapper updates, and pure `MESH:` identifier extraction utility required across all user stories

**⚠️ CRITICAL**: Complete this phase before starting User Story phases

- [X] T002 [P] Add `private String meshUi;` field (framework-free, preserving `@Builder`, `@Getter`, `@Setter`, `@ToString`) in `src/main/java/com/biopatternsg/domain/model/mesh/MeshInfo.java`
- [X] T003 [P] Add `private String meshUi;` field (framework-free, preserving `@Data`, `@Builder`, `@NoArgsConstructor`, `@AllArgsConstructor`) in `src/main/java/com/biopatternsg/domain/model/mesh/SummaryMesh.java`
- [X] T004 [P] Add `Optional<MeshInfo> findByMeshUi(String meshUi);` to outbound port `src/main/java/com/biopatternsg/domain/port/out/repositories/MeshOntologyRepository.java`
- [X] T005 [P] Add `private String meshUi;` field to MongoDB entity `src/main/java/com/biopatternsg/infrastructure/mongo/MeshTermCollection.java`
- [X] T006 Update static mapper `src/main/java/com/biopatternsg/infrastructure/mapper/MeshTermMapper.java` to map `meshUi` bidirectionally in `collectionToModel` and `modelToCollection` (depends on T002, T005)
- [X] T007 Implement `findByMeshUi(String meshUi)` querying `{meshUi: ?1}` and mapping via `MeshTermMapper::collectionToModel` in `src/main/java/com/biopatternsg/infrastructure/adapters/out/MeshOntologyRepositoryAdapter.java` (depends on T004, T006)
- [X] T008 [P] Create `public final` utility class `MeshIdentifierResolver` with private constructor and `public static Optional<String> extractMeshUi(BiologicalObject biologicalObject)` (null-safe scan of `identifiers` for first trimmed entry starting with case-insensitive `"MESH:"` and non-empty code after `":"`) in `src/main/java/com/biopatternsg/application/services/MeshIdentifierResolver.java`
- [X] T009 [P] Create unit tests for `MeshIdentifierResolver` (valid `MESH:D002784`, `mesh:C553219`, mixed prefixes, malformed `"MESH:"`/`"MESH:   "`, null/empty) in `src/test/java/com/biopatternsg/application/services/MeshIdentifierResolverTest.java` and update `meshUi` mapping assertions in `src/test/java/com/biopatternsg/infrastructure/mapper/MeshTermMapperTest.java` (depends on T006, T008)

**Checkpoint**: Domain models, persistence mapping, `findByMeshUi`, and `MeshIdentifierResolver` are ready for all user stories

---

## Phase 3: User Story 1 - Exact MeSH Term Resolution and Ancestor Tree Construction via MESH Identifier (Priority: P1) 🎯 MVP

**Goal**: Resolve MeSH terms exclusively via `MESH:<code>`, enforce `meshUi` and `meshId` idempotency, persist `meshUi` on root and ancestor nodes, notify `biologicalObjectsService`, and remove obsolete fuzzy synonym matching

**Independent Test**: Run `BuildMeshOntologyTreeUseCaseTest` covering valid `MESH:<code>`, missing/malformed identifiers abort, `findByMeshUi` hit, empty `esearch` `idlist` abort, `findByMeshId` hit, Supplemental Concept Record with empty parents/synonyms, and full ancestor traversal with `meshUi`

### Implementation & Tests for User Story 1

- [X] T010 [P] [US1] Clarify `meshUi` parameter naming across `src/main/java/com/biopatternsg/domain/port/out/external_repositories/MeshOntologyRepoWeb.java`, `src/main/java/com/biopatternsg/application/services/MeshOntologyService.java`, `src/main/java/com/biopatternsg/application/services/impl/MeshOntologyServiceImpl.java`, `src/main/java/com/biopatternsg/infrastructure/external_services/QueryMesh.java`, and `src/main/java/com/biopatternsg/infrastructure/adapters/out/external_repositories/MeshAdapter.java`
- [X] T011 [US1] Refactor `src/main/java/com/biopatternsg/application/usecase/BuildMeshOntologyTreeUseCase.java` to extract `meshUi` via `MeshIdentifierResolver.extractMeshUi`, abort with sanitized `log.warn` if absent, check `findByMeshUi(meshUi)` before NCBI (updating `biologicalObjectsService.updateMeshId` on hit), take first UID from `getMeshTermIds(meshUi)` (aborting safely if empty), check `findByMeshId(uid)` (updating `meshId` without duplicating), build and persist root `MeshInfo` with `meshUi` (falling back to extracted `meshUi` if summary `meshUi` is null/blank) and name fallback (`effectiveName` → first synonym → `uid`), populate `.meshUi(summary.getMeshUi())` in `buildAncestorMeshInfo`, sanitize all external log values with `LogSanitizer.sanitize(...)`, and remove `findFirstMatchTerm(...)` and `containSynonym(...)` (depends on T010)
- [X] T012 [US1] Update unit tests in `src/test/java/com/biopatternsg/application/usecase/BuildMeshOntologyTreeUseCaseTest.java` covering all US1 acceptance scenarios and edge cases (depends on T011)

**Checkpoint**: User Story 1 (MVP) is complete and independently testable

---

## Phase 4: User Story 2 - Identifier Propagation and Early Intake Validation Before Queuing (Priority: P2)

**Goal**: Propagate optional `hgncId`, `uniprotId`, and `identifiers` from REST intake into `BiologicalObject` (backward-compatible when omitted) and reject objects without valid `MESH:<code>` or already stored by `meshUi` before queuing on RabbitMQ

**Independent Test**: Run `OntologyRequestMapperTest`, `MeshOntologyControllerTest`, and `SendBiologicalObjectToQueueUseCaseTest` verifying backward-compatible payloads, full field propagation, early rejection of missing/malformed `MESH:` identifiers, and `findByMeshUi` deduplication

### Implementation & Tests for User Story 2

- [X] T013 [P] [US2] Add optional `String hgncId`, `String uniprotId`, and `List<String> identifiers` components to record `src/main/java/com/biopatternsg/infrastructure/dtos/BuildMeshTreeRequest.java`
- [X] T014 [US2] Update `requestToModel(BuildMeshTreeRequest)` in `src/main/java/com/biopatternsg/infrastructure/mapper/OntologyRequestMapper.java` to map `hgncId`, `uniprotId`, and `safeList(request.identifiers())` (depends on T013)
- [X] T015 [P] [US2] Update `src/main/java/com/biopatternsg/application/usecase/SendBiologicalObjectToQueueUseCase.java` to validate `MeshIdentifierResolver.extractMeshUi(biologicalObject)` early (aborting with sanitized `log.warn` if absent), check `meshOntologyRepository.findByMeshUi(meshUi)` alongside existing name/synonym checks when present, and sanitize all external log values via `LogSanitizer.sanitize(...)`
- [X] T016 [P] [US2] Update unit tests in `src/test/java/com/biopatternsg/infrastructure/mapper/OntologyRequestMapperTest.java` and `src/test/java/com/biopatternsg/infrastructure/adapters/in/restcontrollers/MeshOntologyControllerTest.java` for new `BuildMeshTreeRequest` fields and backward-compatible null/omitted fields (depends on T013, T014)
- [X] T017 [P] [US2] Update unit tests in `src/test/java/com/biopatternsg/application/usecase/SendBiologicalObjectToQueueUseCaseTest.java` covering missing/malformed `MESH:` rejection, existing `meshUi` deduplication, and valid new `MESH:` queue dispatch (depends on T015)

**Checkpoint**: User Stories 1 and 2 are complete and independently testable

---

## Phase 5: User Story 3 - JSON-Based External MeSH Catalog Integration and Obsolete Cleanup (Priority: P3)

**Goal**: Migrate `MeshOntologyHttpClient`, `QueryMeshImpl`, `ESearchResult`, and `ESummaryResult` from XML/JAXB + `DoctypeRemovalFilter` to Jackson JSON (`retmode=json`) handling dynamic `result.<uid>` keys, deduplicated numeric parents, `ds_meshterms`, and `ds_meshui`

**Independent Test**: Run `ESearchResultTest`, `ESummaryResultTest`, and `QueryMeshImplTest` validating JSON deserialization of NCBI `esearch` and `esummary` payloads (including dynamic `<uid>`, duplicate numeric `parent`, null/`0` `parent`, `ds_meshui`, and empty `ds_idxlinks`), confirming `DoctypeRemovalFilter` is removed

### Implementation & Tests for User Story 3

- [X] T018 [P] [US3] Replace JAXB XML DTO with Jackson JSON DTO (`@JsonIgnoreProperties(ignoreUnknown = true)`, mapping `esearchresult.idlist` with null-safe accessor) in `src/main/java/com/biopatternsg/infrastructure/external_services/dto/mesh/ESearchResult.java`
- [X] T019 [P] [US3] Replace JAXB/DOM XML DTO with Jackson JSON DTO (`@JsonIgnoreProperties(ignoreUnknown = true)`, `JsonNode result` with dynamic `<uid>` extraction for ordered `ds_meshterms`, deduplicated non-zero `ds_idxlinks[*].parent` as `String`, and `ds_meshui`) in `src/main/java/com/biopatternsg/infrastructure/external_services/dto/mesh/ESummaryResult.java`
- [X] T020 [US3] Update `src/main/java/com/biopatternsg/infrastructure/clients/external_clients/MeshOntologyHttpClient.java` to remove `@RegisterProvider(DoctypeRemovalFilter.class)`, switch `@Produces`/`@Consumes` to `MediaType.APPLICATION_JSON`, and add `@QueryParam("retmode") String retmode` to `search` and `summary` (depends on T018, T019)
- [X] T021 [US3] Delete obsolete XML filter `src/main/java/com/biopatternsg/infrastructure/clients/external_clients/DoctypeRemovalFilter.java` (depends on T020)
- [X] T022 [US3] Update `src/main/java/com/biopatternsg/infrastructure/external_services/impl/QueryMeshImpl.java` to invoke `esearch.fcgi` with `retmode="json"` and `retmax=1`, invoke `esummary.fcgi` with `retmode="json"`, extract `parents`, `meshSynonyms`, and `meshUi` into `SummaryMesh`, and preserve 500 ms throttling with `Thread.currentThread().interrupt()` (depends on T020)
- [X] T023 [P] [US3] Create `src/test/java/com/biopatternsg/infrastructure/external_services/dto/mesh/ESearchResultTest.java` and rewrite `src/test/java/com/biopatternsg/infrastructure/external_services/dto/mesh/ESummaryResultTest.java` for JSON deserialization edge cases (depends on T018, T019)
- [X] T024 [P] [US3] Create `src/test/java/com/biopatternsg/infrastructure/external_services/impl/QueryMeshImplTest.java` verifying JSON client calls, null/empty handling, and `SummaryMesh` construction (depends on T022)

**Checkpoint**: All 3 user stories are complete and independently testable

---

## Phase 6: Polish & Cross-Cutting Concerns (Documentation & Quality Gates)

**Purpose**: Synchronize mandatory `.agents/` documentation, audit security/clean-code rules, and pass all Maven/ArchUnit/Governance gates

- [X] T025 [P] Update English use-case documentation (flow, contracts, failure/abort scenarios, Mermaid `sequenceDiagram`) in `.agents/use_cases/BuildMeshOntologyTreeUseCase.md`
- [X] T026 [P] Update English use-case documentation (flow, contracts, early `MESH:`/`meshUi` validation, Mermaid `sequenceDiagram`) in `.agents/use_cases/SendBiologicalObjectToQueueUseCase.md`
- [X] T027 [P] Update `.agents/architecture.md` to document `ncbi-api` JSON (`retmode=json`), `meshUi` in `MeshTermCollection`, and removal of `DoctypeRemovalFilter`
- [X] T028 Audit all new/modified Java files for Apache 2.0 license headers, `LogSanitizer.sanitize(...)` on all external log inputs (CWE-117), and max-3-parameter method discipline
- [X] T029 Run full verification gates per `specs/006-mesh-identifier-json-refactor/quickstart.md`: `./mvnw clean compile`, `./mvnw test -Dtest=ArchitectureLayerTest,DocumentationGovernanceTest`, and `./mvnw test`

---

## Dependencies & Execution Order

### Phase Dependencies

- **Phase 1 (Setup)**: Starts immediately.
- **Phase 2 (Foundational)**: Depends on Phase 1 — **BLOCKS** Phases 3, 4, and 5.
- **Phases 3, 4, 5 (US1, US2, US3)**: All depend on Phase 2; independent of each other and can proceed in parallel or sequentially in priority order (`P1 → P2 → P3`).
- **Phase 6 (Polish)**: Depends on Phases 3, 4, and 5.

### Parallel Opportunities

- **Phase 2**: T002, T003, T004, T005, T008 can run in parallel; then T006 → T007, and T009 in parallel once T006 & T008 finish.
- **Phase 3 (US1)**: T010 → T011 → T012.
- **Phase 4 (US2)**: T013 and T015 in parallel; then T014 → T016 in parallel with T017.
- **Phase 5 (US3)**: T018 and T019 in parallel; then T020 → T021 & T022; T023 and T024 in parallel once their respective DTO/impl tasks finish.
- **Phase 6**: T025, T026, T027 in parallel; then T028 → T029.

### Implementation Strategy

- **MVP First**: Complete Phases 1–3 (US1) and validate with `BuildMeshOntologyTreeUseCaseTest`.
- **Incremental Delivery**: Add Phase 4 (US2 intake propagation + early validation), then Phase 5 (US3 JSON client migration + XML cleanup), then Phase 6 (documentation & full verification gates).
