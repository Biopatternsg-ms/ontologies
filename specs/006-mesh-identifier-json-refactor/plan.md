# Implementation Plan: MeSH Ontology Resolution via MESH Identifier and JSON Integration

**Branch**: `006-mesh-identifier-json-refactor` | **Date**: 2026-12-18 | **Spec**: [spec.md](spec.md)

**Input**: Feature specification from `/specs/006-mesh-identifier-json-refactor/spec.md`

## Summary

Refactor MeSH ontology search and ancestor tree construction in `services/ontologies` so that biological objects are resolved exclusively via their explicit `MESH:<code>` identifier (eliminating ambiguous text search and fuzzy synonym matching), migrate the external NCBI E-utilities integration (`esearch.fcgi` and `esummary.fcgi`) from XML/JAXB + `DoctypeRemovalFilter` to structured JSON (`retmode=json`) using Jackson, persist the official `meshUi` field in MongoDB (`mesh_ontology`) for both root and ancestor terms, enforce early `MESH:` and `meshUi` idempotency checks before RabbitMQ dispatch, sanitize all external values in logs (CWE-117), and synchronize `.agents/` use-case and architecture documentation.

## Technical Context

**Language/Version**: Java 21 (`maven.compiler.release=21`)
**Primary Dependencies**: Quarkus 3.24.2 (`quarkus-rest`, `quarkus-rest-jackson`, `quarkus-rest-client`, `quarkus-rest-client-jackson`, `quarkus-mongodb-panache`, `quarkus-messaging-rabbitmq`, `quarkus-hibernate-validator`), Lombok 1.18.34, SLF4J/JBoss Logging
**Storage**: MongoDB via Panache (`MeshTermCollection` → `mesh_ontology`, adding `meshUi` field and `findByMeshUi` query)
**Testing**: JUnit 5 (`quarkus-junit5`), Mockito, RestAssured, ArchUnit 1.4.1 (`ArchitectureLayerTest`, `DocumentationGovernanceTest`)
**Target Platform**: Linux server (containerized Quarkus microservice)
**Project Type**: Microservice (`services/ontologies`, Hexagonal Architecture)
**Performance Goals**: Reduce root MeSH resolution from up to 10 external candidate summary calls to at most 1 `esearch` + 1 `esummary` call (with existing 500 ms throttling per NCBI request) and eliminate wasted NCBI/RabbitMQ traffic for objects without valid `MESH:` identifiers
**Constraints**: Strict Hexagonal layer isolation (ArchUnit-enforced), max 3 parameters on Use Case/Service/Adapter methods, stateless static mappers, mandatory `LogSanitizer.sanitize(...)` on all untrusted log values (CWE-117), backward-compatible REST payload (`identifiers`, `hgncId`, `uniprotId` optional), Apache 2.0 license headers
**Scale/Scope**: Single microservice (`services/ontologies`), ~14 production files modified/added/deleted + unit tests + 3 `.agents/` documentation files

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

| Principle | Pre-Design Gate | Post-Design Re-Check | Notes |
|-----------|-----------------|----------------------|-------|
| **I. Hexagonal Layer Isolation** | PASS | PASS | `BiologicalObject`, `MeshInfo`, `SummaryMesh`, and `MeshOntologyRepository` remain framework-free in `domain.*`. Jackson `@JsonIgnoreProperties` / `JsonNode` reside strictly in `infrastructure.external_services.dto.mesh.*`. |
| **II. Use Cases & Application Services Encapsulation** | PASS | PASS | `MeshIdentifierResolver` is a pure static utility in `application.services` (matching `BiologicalObjectNameResolver`); Use Cases only depend on ports, `MeshOntologyService` interface, and static resolvers—never on `application.services.impl.*`. |
| **III. Zero Business Logic in Adapters** | PASS | PASS | `MeshOntologyController` and `MeshQueueConsumerRabbitImpl` remain thin; `MeshOntologyRepositoryAdapter` and `MeshAdapter`/`QueryMeshImpl` only adapt MongoDB and NCBI JSON responses into Domain Models. |
| **IV. Java 21 Clean Code & Method Discipline** | PASS | PASS | All Use Case, Service, and Adapter methods stay ≤ 3 parameters; Java `record` DTOs (`BuildMeshTreeRequest`, `ESearchResult`, `ESummaryResult`); constructor injection; `toString()` preserved on domain models and DTOs; all external values passed to `log.*` sanitized with `LogSanitizer.sanitize(...)`. |
| **V. Stateless Pure Mappers, Naming & Documentation** | PASS | PASS | `MeshTermMapper` and `OntologyRequestMapper` remain `public final` with private constructors and static null-safe methods; `.agents/use_cases/BuildMeshOntologyTreeUseCase.md`, `.agents/use_cases/SendBiologicalObjectToQueueUseCase.md`, and `.agents/architecture.md` updated and verified via `DocumentationGovernanceTest`. |

## Project Structure

### Documentation (this feature)

```text
specs/006-mesh-identifier-json-refactor/
├── plan.md                              # This file (/speckit-plan output)
├── research.md                          # Phase 0 technical decisions
├── data-model.md                        # Phase 1 domain, persistence, and DTO models
├── quickstart.md                        # Phase 1 validation scenarios and gates
├── contracts/
│   ├── rest-mesh-intake.md              # REST intake & RabbitMQ payload contract
│   └── ncbi-eutilities-json.md          # NCBI esearch/esummary JSON contract
├── checklists/
│   └── requirements.md                  # Spec quality checklist
└── tasks.md                             # Phase 2 output (/speckit-tasks - NOT created here)
```

### Source Code (repository root)

```text
src/main/java/com/biopatternsg/
├── domain/
│   ├── model/mesh/
│   │   ├── BiologicalObject.java                     # Verified (already has hgncId, uniprotId, identifiers)
│   │   ├── MeshInfo.java                             # Add meshUi field
│   │   └── SummaryMesh.java                          # Add meshUi field
│   └── port/out/
│       ├── repositories/MeshOntologyRepository.java  # Add findByMeshUi(String meshUi)
│       └── external_repositories/MeshOntologyRepoWeb.java # Clarify parameter name (meshUi)
├── application/
│   ├── services/
│   │   ├── MeshIdentifierResolver.java               # NEW: extractMeshUi(BiologicalObject)
│   │   └── MeshOntologyService.java                  # Clarify parameter name (meshUi)
│   └── usecase/
│       ├── BuildMeshOntologyTreeUseCase.java         # Refactor to MESH: exact resolution + meshUi + remove fuzzy synonym matching
│       └── SendBiologicalObjectToQueueUseCase.java   # Add early MESH: validation + findByMeshUi check
└── infrastructure/
    ├── dtos/
    │   └── BuildMeshTreeRequest.java                 # Add optional hgncId, uniprotId, identifiers
    ├── mapper/
    │   ├── OntologyRequestMapper.java                # Map hgncId, uniprotId, identifiers
    │   └── MeshTermMapper.java                       # Map meshUi bidirectionally
    ├── mongo/
    │   └── MeshTermCollection.java                   # Add meshUi field
    ├── adapters/out/
    │   └── MeshOntologyRepositoryAdapter.java        # Implement findByMeshUi(String meshUi)
    ├── clients/external_clients/
    │   ├── MeshOntologyHttpClient.java               # Switch to JSON (retmode=json), remove DoctypeRemovalFilter
    │   └── DoctypeRemovalFilter.java                 # DELETE (obsolete XML filter)
    └── external_services/
        ├── dto/mesh/
        │   ├── ESearchResult.java                    # Replace JAXB XML DTO with Jackson JSON DTO
        │   └── ESummaryResult.java                   # Replace JAXB XML/DOM DTO with Jackson JsonNode DTO
        └── impl/
            └── QueryMeshImpl.java                    # Call JSON endpoints, extract parents/synonyms/meshUi

src/test/java/com/biopatternsg/
├── application/
│   ├── services/MeshIdentifierResolverTest.java      # NEW
│   └── usecase/
│       ├── BuildMeshOntologyTreeUseCaseTest.java     # Update for MESH: flow, idempotency, meshUi
│       └── SendBiologicalObjectToQueueUseCaseTest.java # Update for MESH: validation & findByMeshUi
└── infrastructure/
    ├── adapters/in/restcontrollers/MeshOntologyControllerTest.java # Update BuildMeshTreeRequest constructor
    ├── external_services/
    │   ├── dto/mesh/
    │   │   ├── ESearchResultTest.java                # NEW
    │   │   └── ESummaryResultTest.java               # Rewrite for JSON deserialization
    │   └── impl/QueryMeshImplTest.java               # NEW
    └── mapper/
        ├── MeshTermMapperTest.java                   # Add meshUi assertions
        └── OntologyRequestMapperTest.java            # Add hgncId, uniprotId, identifiers assertions

.agents/
├── architecture.md                                   # Update ncbi-api JSON, meshUi, remove DoctypeRemovalFilter
└── use_cases/
    ├── BuildMeshOntologyTreeUseCase.md               # Update flow, contracts, Mermaid sequenceDiagram
    └── SendBiologicalObjectToQueueUseCase.md         # Update flow, contracts, Mermaid sequenceDiagram
```

**Structure Decision**: Existing single-service Hexagonal Architecture under `services/ontologies`. All new and modified components fit directly into the established `domain`, `application`, and `infrastructure` packages without introducing new modules or layers.

## Complexity Tracking

No Constitution Check violations. No deviations require justification.
