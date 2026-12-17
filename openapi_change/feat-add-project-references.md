# Feature: Upload Reference Files to an Existing Project

**Date:** 2026-06-24
**Version bump:** `2.3.0` → `2.4.0`

---

## Summary

Adds `POST /api/projects/{id}/references` so the customer or an admin can attach more
reference files to a project after it's created — previously, references could only be
attached at project-creation time (`POST /api/projects` with the `files` part).

Storage path in R2 is unchanged: `orivo/{projectId}/reference/{uuid}.{ext}`.

---

## New Endpoint

### `POST /api/projects/{id}/references`

**Request:** `multipart/form-data` with one part:
- **`files`** — one or more files (PNG, JPG, PDF — max 20 MB each, max 6 files per request).

```js
const form = new FormData();
files.forEach(f => form.append('files', f));
await axios.post(`/api/projects/${projectId}/references`, form);
```

**Response `201 Created`** — only the newly added references:

```json
{
  "success": true,
  "message": "References uploaded successfully",
  "data": [
    {
      "id": 9,
      "name": "wireframe.pdf",
      "kind": "pdf",
      "fileSize": "1.1 MB",
      "url": "/api/projects/42/references/9"
    }
  ]
}
```

Call `GET /api/projects/{id}/references` afterward to see the full updated list.

**Error cases:**

| Status | Code | Condition |
|--------|------|-----------|
| `400` | `NO_FILES_PROVIDED` | `files` part missing or empty |
| `400` | `INVALID_FILE_TYPE` | A file is not PNG, JPG, or PDF |
| `400` | `FILE_TOO_LARGE` | A file exceeds 20 MB |
| `401` | `UNAUTHORIZED` | Not authenticated |
| `403` | `FORBIDDEN_ACCESS` | Authenticated but not the project's customer or admin |
| `404` | `PROJECT_NOT_FOUND` | Project ID does not exist |

---

## Access Control

Same rule as the other reference endpoints: caller must be the project's customer or an
`ADMIN`.
