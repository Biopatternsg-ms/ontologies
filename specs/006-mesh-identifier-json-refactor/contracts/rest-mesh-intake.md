# Contract: MeSH Tree Intake REST Endpoint & RabbitMQ Message

**Feature**: `006-mesh-identifier-json-refactor`
**Endpoint**: `POST /mesh-ontology/mesh`
**Queue**: `mesh-queue` (Exchange: `exchange-ncbi`, Channels: `ncbi-out` → `ncbi-in`)

## 1. HTTP Request (`POST /mesh-ontology/mesh`)

- **Content-Type**: `application/json`
- **Response**: `202 Accepted` with `MessageResponse` (asynchronous dispatch preserved).

### Request Payload (`BuildMeshTreeRequest`)

```json
{
  "id": "bio-123",
  "name": "Cholesterol",
  "symbol": "CHOL",
  "hgncId": "HGNC:11998",
  "uniprotId": "P04637",
  "synonyms": ["Cholesterol", "Epicholesterol"],
  "identifiers": [
    "HGNC:11998",
    "MESH:D002784",
    "UNIPROT:P04637"
  ]
}
```

### Field Compatibility

| Field | Type | Required | Notes |
|-------|------|----------|-------|
| `id` | `string` | Optional | Biological object ID forwarded to `search-biological-objects` on `meshId` update |
| `name` | `string` | Optional | Primary biological object name |
| `symbol` | `string` | Optional | Preferred effective name when present |
| `hgncId` | `string` | Optional *(NEW)* | Backward-compatible when omitted |
| `uniprotId` | `string` | Optional *(NEW)* | Backward-compatible when omitted |
| `synonyms` | `string[]` | Optional | Defaults to `[]` when null/omitted |
| `identifiers` | `string[]` | Optional *(NEW)* | Defaults to `[]` when null/omitted; must contain a valid `MESH:<code>` entry for processing to proceed |

## 2. RabbitMQ Message Payload (`BiologicalObject`)

Serialized JSON emitted on `ncbi-out` and consumed on `ncbi-in` (`JsonObject.mapTo(BiologicalObject.class)`):

```json
{
  "id": "bio-123",
  "name": "Cholesterol",
  "symbol": "CHOL",
  "hgncId": "HGNC:11998",
  "uniprotId": "P04637",
  "synonyms": ["Cholesterol", "Epicholesterol"],
  "identifiers": ["HGNC:11998", "MESH:D002784", "UNIPROT:P04637"]
}
```

## 3. Downstream Callback Contract (Unchanged)

- `PATCH /biological-object/update-mesh-id` on `search-biological-objects` (`biological-objects-api`).
- Payload continues to send `biologicalObjectId` and numeric `meshId` (e.g., `"68002784"`).
