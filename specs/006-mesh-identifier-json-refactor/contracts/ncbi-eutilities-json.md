# Contract: NCBI E-utilities MeSH JSON API (`ncbi-api`)

**Feature**: `006-mesh-identifier-json-refactor`
**Base URL Config Key**: `ncbi-api` (`https://eutils.ncbi.nlm.nih.gov/entrez/eutils`)
**Media Type**: `application/json` (`retmode=json`)

## 1. ESearch (`GET /esearch.fcgi`)

### Request Parameters

| Query Param | Value | Purpose |
|-------------|-------|---------|
| `db` | `mesh` | Target NCBI MeSH database |
| `term` | `<meshUi>` (e.g., `D002784` or `C553219`) | Exact MeSH UI extracted after `MESH:` |
| `retmode` | `json` | Request JSON response format |
| `retmax` | `1` | Limit to exact match UID |
| `tool` | `biomed3` | NCBI client identification |

### Response Schema (Relevant Fields)

```json
{
  "header": {
    "type": "esearch",
    "version": "0.3"
  },
  "esearchresult": {
    "count": "1",
    "retmax": "1",
    "retstart": "0",
    "idlist": ["68002784"]
  }
}
```

- **Extraction**: First element of `esearchresult.idlist` (`"68002784"`). Empty or missing `idlist` aborts processing safely.

## 2. ESummary (`GET /esummary.fcgi`)

### Request Parameters

| Query Param | Value | Purpose |
|-------------|-------|---------|
| `db` | `mesh` | Target NCBI MeSH database |
| `id` | `<uid>` (e.g., `68002784`) | Numeric MeSH UID |
| `retmode` | `json` | Request JSON response format |

### Response Schema (Relevant Fields)

```json
{
  "header": {
    "type": "esummary",
    "version": "0.3"
  },
  "result": {
    "uids": ["68002784"],
    "68002784": {
      "uid": "68002784",
      "ds_meshterms": ["Cholesterol", "Epicholesterol"],
      "ds_idxlinks": [
        {
          "parent": 68002782,
          "treenum": "D04.210.500.247.222.284",
          "children": ["68015071"]
        },
        {
          "parent": 68013261,
          "treenum": "D04.210.500.247.808.197",
          "children": ["68015071"]
        },
        {
          "parent": 68013261,
          "treenum": "D10.570.938.208",
          "children": ["68015071"]
        }
      ],
      "ds_meshui": "D002784"
    }
  }
}
```

### Extraction Rules

1. Look up dynamic child node `result.<uid>`.
2. `ds_meshterms`: Extract non-null, non-blank strings into an ordered `Set<String>`. Missing/null → empty set.
3. `ds_idxlinks[*].parent`: Convert numeric or text `parent` to `String`, discard null, blank, or `"0"`, and deduplicate into a `Set<String>` (e.g., `["68002782", "68013261"]`). Missing/null → empty set.
4. `ds_meshui`: Extract as `String` (null if missing/null).
