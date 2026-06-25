# Refactor: Reference File Access — Indirect Links + Inline Base64

**Date:** 2026-06-24
**Version bump:** `2.2.0` → `2.3.0`

---

## Summary

Removes presigned R2 download URLs from the API entirely — no response ever exposes the R2
host/bucket again.

- `GET /api/projects/{id}/references` (list), `GET /api/projects/{id}` (project detail), and
  `PATCH /api/projects/{id}/links` no longer return a presigned R2 URL per reference item.
  Each item's `url` is now a relative link back to this API's single-reference endpoint.
- `GET /api/projects/{id}/references/{referenceId}` (single) no longer returns any R2 URL at
  all. The server downloads the object from R2 and returns its content inline as a
  Base64-encoded string in a new `content` field. `url` is omitted from this response.
- The `S3Presigner` bean and `StorageService.getPresignedUrl` are removed from the backend —
  there is no longer any code path that generates a presigned URL.

---

## Breaking Changes

- `ProjectReferenceResponse.url` is no longer a presigned download link anywhere. It is always
  a relative link to the single-reference endpoint (or omitted, on that endpoint itself).
  Clients that previously opened `url` directly as a download href/`src` must switch to calling
  the single-reference endpoint and reading `content` (Base64) instead.

---

## New Endpoints

None — existing endpoints changed shape.

---

## Updated Response Shapes

### `GET /api/projects/{id}/references`

```json
{
  "success": true,
  "message": "References retrieved successfully",
  "data": [
    {
      "id": 7,
      "name": "brand-guide.pdf",
      "kind": "pdf",
      "fileSize": "2.4 MB",
      "url": "/api/projects/42/references/7"
    }
  ]
}
```

### `GET /api/projects/{id}/references/{referenceId}`

```json
{
  "success": true,
  "message": "Reference retrieved successfully",
  "data": {
    "id": 7,
    "name": "brand-guide.pdf",
    "kind": "pdf",
    "fileSize": "2.4 MB",
    "content": "JVBERi0xLjQKJ..."
  }
}
```

---

## Frontend Integration Notes

- To render a file list, call `GET /api/projects/{id}/references` and show `name`, `kind`,
  `fileSize`. Treat `url` as an internal link, not a direct download href.
- To actually view/download a file, call `GET /api/projects/{id}/references/{referenceId}`
  and decode `content` (Base64) using `kind` to pick a MIME type / renderer (`image` → `<img>`
  data URI, `pdf` → PDF viewer, `file` → raw download).
- `GET /api/projects/{id}` and `PATCH /api/projects/{id}/links` now also return the relative
  link form in `references[].url` — resolve via the single-reference endpoint to get content.

---

## Access Control

Unchanged: the caller must be the project's customer or an `ADMIN`.
