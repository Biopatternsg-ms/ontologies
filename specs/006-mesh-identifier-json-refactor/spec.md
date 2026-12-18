# Feature Specification: MeSH Ontology Resolution via MESH Identifier and JSON Integration

**Feature Branch**: `006-mesh-identifier-json-refactor`

**Created**: 2026-12-18

**Status**: Draft

**Input**: User description: "basado en /home/yacson/Proyectos/biopatternsg-ms/SDD/ontologies/refactor_mesh"

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Exact MeSH Term Resolution and Ancestor Tree Construction via MESH Identifier (Priority: P1)

As a biological data pipeline operator, I want the ontology service to resolve MeSH terms exclusively using the explicit `MESH:<code>` identifier carried by each biological object (instead of fuzzy name and synonym matching) and store the official MeSH Unique Identifier (`meshUi`) on the root term and all of its ancestors, so that ontology trees are accurate, faster to build, and free of false-positive matches.

**Why this priority**: Eliminating ambiguous text-based searches and fuzzy synonym matching is the core value of this refactoring. It directly prevents incorrect ontology linkages, reduces redundant external lookups, and enriches stored ontology records with the authoritative `meshUi`.

**Independent Test**: Submit a biological object containing a valid `MESH:<code>` identifier (such as `MESH:D002784` or `MESH:C553219`) through the MeSH ontology tree-building workflow and verify that the service resolves the exact numeric MeSH identifier via JSON search, stores the term and all missing ancestors with their official `meshUi`, terms/synonyms, and deduplicated parent links, and notifies the biological-object catalog with the numeric `meshId`.

**Acceptance Scenarios**:

1. **Given** a biological object whose `identifiers` list contains `"MESH:D002784"` (alongside other identifiers such as `"HGNC:11998"` or `"UNIPROT:P04637"`), **When** the ontology tree-building workflow processes the object, **Then** it extracts `"D002784"`, queries the external MeSH catalog in JSON format for that exact code, retrieves the first returned numeric identifier (e.g., `"68002784"`), retrieves its JSON summary, persists the term with `meshId`, `meshUi`, name, synonyms, and deduplicated parent identifiers, notifies the biological-object catalog with `meshId`, and iteratively persists all missing ancestor terms with their own `meshUi`, synonyms, and parent links.
2. **Given** a biological object whose `identifiers` list contains a Supplemental Concept Record identifier (such as `"MESH:C553219"`) whose external summary has no parent links or no synonyms, **When** the workflow processes the object, **Then** it persists the term with its `meshUi` and empty parent/synonym collections without errors and completes ancestor traversal cleanly.
3. **Given** a biological object with no `identifiers`, an empty `identifiers` list, or no valid `MESH:<code>` entry, **When** the workflow receives the object, **Then** it records a sanitized warning log and aborts immediately without contacting the external MeSH catalog.
4. **Given** a biological object whose extracted `meshUi` already exists in the local MeSH ontology store, **When** the workflow processes the object, **Then** it reuses the existing record's numeric `meshId` to ensure the biological-object catalog is updated, logs the reuse safely, and skips external MeSH lookups and duplicate persistence.
5. **Given** a biological object whose extracted `meshUi` is not yet stored locally, but whose resolved numeric `meshId` from the external search already exists in the local MeSH ontology store, **When** the workflow processes the object, **Then** it notifies the biological-object catalog with that `meshId` and finishes without duplicating the ontology record or re-fetching its summary.

---

### User Story 2 - Identifier Propagation and Early Intake Validation Before Queuing (Priority: P2)

As an upstream client submitting biological objects for asynchronous MeSH ontology enrichment, I want the intake endpoint to accept optional `identifiers`, `hgncId`, and `uniprotId` attributes (remaining backward-compatible when omitted) and validate the presence of a valid `MESH:<code>` identifier and existing `meshUi` records before queuing work, so that invalid or already-indexed objects do not consume queue capacity or trigger avoidable background work.

**Why this priority**: Early filtering at intake prevents wasted asynchronous processing and ensures incoming requests faithfully carry the new identifier fields into the background workflow.

**Independent Test**: Submit requests to the MeSH tree-building intake endpoint with valid `MESH:<code>` identifiers, without `identifiers`, and with already-stored `meshUi` values, verifying that only eligible objects are queued while legacy payloads without the new optional fields are accepted gracefully without schema errors.

**Acceptance Scenarios**:

1. **Given** an intake request containing `identifiers`, `hgncId`, and `uniprotId` along with a valid `MESH:<code>` entry not yet stored in the ontology store, **When** the request is submitted, **Then** all identifier attributes are preserved and forwarded to the asynchronous processing queue.
2. **Given** an intake request with no valid `MESH:<code>` identifier (missing, empty, or malformed), **When** the request is submitted, **Then** the service logs a sanitized notice and does not enqueue the object for background processing.
3. **Given** an intake request whose `MESH:<code>` identifier already exists in the local MeSH ontology store, **When** the request is submitted, **Then** the service detects the existing record by `meshUi` and avoids redundant queuing.
4. **Given** a legacy client request that omits `identifiers`, `hgncId`, and `uniprotId`, **When** the request is submitted, **Then** the intake layer accepts the payload without deserialization failure and handles the missing `MESH:` identifier cleanly.

---

### User Story 3 - JSON-Based External MeSH Catalog Integration and Obsolete Cleanup (Priority: P3)

As a service maintainer, I want all external MeSH search and term-summary requests to use structured JSON responses rather than XML parsing, with obsolete synonym-matching logic and XML-specific workarounds removed and operational documentation kept in sync, so that the integration is simpler, more reliable, and compliant with project governance standards.

**Why this priority**: Retiring XML parsing workarounds and obsolete fuzzy-matching logic reduces maintenance burden, eliminates fragile document parsing, and ensures the codebase and documentation remain aligned.

**Independent Test**: Execute the full verification suite against mocked JSON search and summary responses (including dynamic identifier keys, numeric parent entries with duplicates, missing optional arrays, and empty result lists) and verify that XML-specific filters and fuzzy synonym matching are no longer used and all governance checks pass.

**Acceptance Scenarios**:

1. **Given** a JSON summary response containing a dynamic key matching the requested numeric MeSH identifier and multiple parent links with duplicate numeric parent IDs, **When** the service parses the response, **Then** it extracts the term list, deduplicates parent IDs as text values (ignoring null or zero values), and extracts the official `meshUi`.
2. **Given** a JSON search response with an empty or absent identifier list, **When** the service processes the response, **Then** it records a sanitized informational log and terminates without requesting a term summary.
3. **Given** any external or user-provided value (object ID, `meshUi`, numeric `meshId`, or name) written to operational logs, **When** logging occurs, **Then** line-break characters are neutralized to prevent log injection.
4. **Given** the updated MeSH intake and tree-building workflows, **When** project documentation and governance checks are reviewed, **Then** use-case documentation (including flow descriptions, contracts, failure scenarios, and sequence diagrams) and architecture documentation accurately reflect the JSON integration, `meshUi` storage, and removal of obsolete XML filtering.

---

### Edge Cases

- **Null or empty biological object / identifiers**: Processing aborts cleanly with a sanitized warning log and zero external MeSH calls or queue messages.
- **Malformed `MESH:` entries** (e.g., `"MESH:"`, `"MESH:   "`, or mixed-case prefixes like `"mesh:D002784"`): Prefix matching is case-insensitive after trimming whitespace; entries with an empty code after the colon are ignored so the service continues scanning for a subsequent valid `MESH:<code>` entry, aborting only if none is valid.
- **Multiple identifiers in different namespaces** (e.g., `["HGNC:11998", "MESH:C553219", "UNIPROT:P04637"]`): Only the code after the first valid `MESH:` prefix is extracted; non-MeSH prefixes are ignored.
- **Empty or missing search results**: When the external MeSH JSON search returns an empty or missing identifier list, processing aborts safely with a sanitized log and does not invoke the summary lookup.
- **Missing parent links or synonyms in summary** (common for Supplemental Concept Records `C...`): Absent collections are treated as empty without null-reference errors; the term is saved with no parents and ancestor traversal finishes cleanly.
- **Duplicate or invalid parent IDs in summary**: Numeric parent IDs repeated across multiple tree branches are deduplicated before persistence and traversal; null or zero parent values are discarded.
- **Missing or blank `meshUi` in root summary**: If the external summary omits `meshUi` for the root term, the service falls back to the `meshUi` extracted from the biological object's `identifiers`.
- **Cycles or already-persisted ancestors**: Any ancestor whose numeric `meshId` already exists in the local MeSH ontology store is skipped without re-querying the external MeSH catalog, preventing redundant calls and infinite loops.
- **Interrupted rate-limiting wait**: Throttling pauses between external catalog requests handle interruption cleanly without silently discarding cancellation signals.

## Requirements *(mandatory)*

### Functional Requirements

- **FR-001**: The service MUST accept and propagate optional `identifiers`, `hgncId`, and `uniprotId` attributes on incoming MeSH ontology tree-building requests and biological object representations while remaining backward-compatible when those fields are omitted.
- **FR-002**: The service MUST extract the MeSH Unique Identifier (`meshUi`) by scanning a biological object's `identifiers` list for the first trimmed entry with a case-insensitive `MESH:` prefix followed by a non-empty code, ignoring malformed entries and non-MeSH prefixes.
- **FR-003**: The service MUST abort processing safely without calling the external MeSH catalog or queuing background work whenever a biological object is missing or has no valid `MESH:<code>` identifier.
- **FR-004**: The service MUST validate before queuing asynchronous MeSH tree-building work that the biological object has a valid `MESH:<code>` identifier and is not already represented in the local MeSH ontology store by `meshUi` (in addition to existing pre-queue checks).
- **FR-005**: The service MUST check the local MeSH ontology store by `meshUi` before querying the external MeSH catalog; when a matching record already exists, it MUST avoid external lookups and duplicate storage while ensuring the biological-object catalog is updated with the stored numeric `meshId`.
- **FR-006**: The service MUST query the external MeSH search service in JSON format using the extracted `meshUi` and select the first returned numeric identifier (`meshId`); if no identifier is returned, it MUST abort safely without requesting a term summary.
- **FR-007**: When the resolved numeric `meshId` already exists in the local MeSH ontology store, the service MUST notify the biological-object catalog with that `meshId` and complete without duplicating the ontology record or fetching its summary.
- **FR-008**: The service MUST query the external MeSH term-summary service in JSON format for the resolved numeric `meshId` and extract from the dynamic identifier entry: the list of MeSH terms/synonyms, the deduplicated list of valid non-zero parent identifiers converted to text, and the official `meshUi`.
- **FR-009**: The service MUST persist `meshUi` alongside `meshId`, `name`, `synonyms`, and `parents` in the local MeSH ontology store for both the root term (falling back to the extracted `meshUi` if absent in the summary) and every newly fetched ancestor term.
- **FR-010**: The service MUST notify the biological-object catalog service with the resolved numeric `meshId` using the existing update contract so downstream consumers remain compatible.
- **FR-011**: The service MUST iteratively traverse deduplicated parent identifiers to fetch and persist all missing ancestors in JSON format, skipping any ancestor already present in the local MeSH ontology store by `meshId`.
- **FR-012**: The service MUST remove obsolete fuzzy synonym-matching search behavior from MeSH tree construction and remove XML-specific filtering/parsing artifacts that are no longer used by the external MeSH integration.
- **FR-013**: The service MUST sanitize all externally sourced or untrusted values (including object IDs, `meshUi`, numeric `meshId`, and names) before writing them to operational logs to prevent log injection.
- **FR-014**: The service MUST support querying the local MeSH ontology store by `meshUi` in addition to existing lookup capabilities.
- **FR-015**: Project use-case documentation and architecture documentation MUST be updated to reflect the `MESH:` identifier extraction flow, `meshUi` persistence, JSON external catalog integration, and removal of obsolete XML filtering.

### Key Entities

- **Biological Object**: Represents a biological entity submitted for ontology enrichment; carries an identifier, name, symbol, synonyms, and optional cross-reference attributes (`identifiers`, `hgncId`, `uniprotId`).
- **MeSH Term**: Represents a persisted node in the local MeSH ontology hierarchy; includes its numeric `meshId`, official `meshUi` (e.g., `D002784` or `C553219`), display `name`, list of `synonyms`, and deduplicated list of parent `meshId` values.
- **MeSH Term Summary**: Represents the parsed external summary of a single MeSH term; includes its official `meshUi`, set of MeSH terms/synonyms, and deduplicated set of parent numeric identifiers.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: 100% of biological objects carrying a valid `MESH:<code>` identifier resolve to their exact MeSH entry in a single external search lookup (maximum 1 search call and 1 summary call for the root term, down from up to 10 candidate summary lookups under the prior fuzzy-matching workflow).
- **SC-002**: 100% of biological objects lacking a valid `MESH:<code>` identifier are rejected prior to external MeSH calls and prior to asynchronous queuing, resulting in zero wasted external catalog requests for unidentifiable objects.
- **SC-003**: 100% of newly persisted MeSH root terms and ancestor terms in the local ontology store include their official `meshUi` attribute alongside deduplicated parent identifiers.
- **SC-004**: 100% of automated unit, architectural boundary, and documentation governance checks pass with zero regressions and zero log-injection findings on externally sourced inputs.

## Assumptions

- **Idempotency on existing `meshUi`**: When the background tree-building workflow finds an existing local MeSH record by `meshUi`, it still ensures the biological-object catalog is updated with that record's stored numeric `meshId` (mirroring the existing `meshId` idempotency behavior) so that newly submitted biological objects referencing an already-indexed MeSH term are properly linked.
- **Root term display name fallback**: When persisting a newly resolved root MeSH term, its display name uses the biological object's effective name, falling back to the first MeSH term from the external summary or the numeric `meshId` if no name is available.
- **Out-of-scope boundaries**: Existing MeSH category classification workflows, standalone synonym-based MeSH search and type-checking capabilities, the downstream biological-object `meshId` update contract, and the existing request-throttling strategy remain unchanged in this feature.
- **XML dependency cleanup**: Shared XML-binding dependencies are only removed if no other module or component in the service references them; otherwise they remain untouched.
