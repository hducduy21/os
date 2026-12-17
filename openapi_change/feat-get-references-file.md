# Feature: Get Project Reference Files

**Date:** 2026-06-05
**Version bump:** `2.1.0` → `2.2.0`

---

## Summary

Adds two endpoints for frontend to retrieve reference files attached to a project.
Files are served via **presigned R2 URLs** — frontend never accesses R2 directly.

Storage path in R2: `orivo/{projectId}/reference/{uuid}.{ext}`

---

## New Endpoints

### `GET /api/projects/{id}/references`

Returns metadata + presigned download URL for **all** reference files of a project.

**Response `200 OK`:**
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
      "url": "https://<r2-domain>/orivo/42/reference/3f8a1b2c.pdf?X-Amz-Signature=..."
    },
    {
      "id": 8,
      "name": "logo.png",
      "kind": "image",
      "fileSize": "340.0 KB",
      "url": "https://<r2-domain>/orivo/42/reference/9a0b1c2d.png?X-Amz-Signature=..."
    }
  ]
}
```

---

### `GET /api/projects/{id}/references/{referenceId}`

Returns metadata + presigned download URL for **one specific** reference file.

**Path parameters:**

| Param | Type | Description |
|-------|------|-------------|
| `id` | `integer` | Project ID |
| `referenceId` | `integer` | Reference file ID |

**Response `200 OK`:**
```json
{
  "success": true,
  "message": "Reference retrieved successfully",
  "data": {
    "id": 7,
    "name": "brand-guide.pdf",
    "kind": "pdf",
    "fileSize": "2.4 MB",
    "url": "https://<r2-domain>/orivo/42/reference/3f8a1b2c.pdf?X-Amz-Signature=..."
  }
}
```

**Error cases:**

| Status | Code | Condition |
|--------|------|-----------|
| `401` | `UNAUTHORIZED` | Not authenticated |
| `403` | `FORBIDDEN_ACCESS` | Authenticated but not the project's customer or admin |
| `404` | `PROJECT_NOT_FOUND` | Project ID does not exist |
| `404` | `PROJECT_REFERENCE_NOT_FOUND` | Reference ID does not exist in this project |

---

## Frontend Integration Notes

### Presigned URL lifetime

- Every `url` in the response is valid for **1 hour** from response time.
- **Do not** store or cache the URL. Call the endpoint again when a fresh link is needed (e.g. user clicks download, or the page is re-mounted).

### Displaying a file list

```
GET /api/projects/{id}/references
Authorization: Bearer <token>
```

Render each item using `name`, `kind`, and `fileSize` for the UI. Only resolve `url` when the user actually clicks to view/download.

### Downloading / previewing a single file

```
GET /api/projects/{id}/references/{referenceId}
Authorization: Bearer <token>
```

Use `url` directly as the `href` for a download link or `src` for an `<img>` / PDF viewer.
Because the URL is presigned, the browser can fetch it without any extra headers.

```tsx
// Example — open file in new tab
const { data } = await api.get(`/api/projects/${projectId}/references/${refId}`);
window.open(data.data.url, '_blank');
```

### `kind` values

| Value | Meaning |
|-------|---------|
| `image` | PNG or JPEG — safe to render inline |
| `pdf` | PDF document |
| `file` | Other file type |

---

## Access Control

Both endpoints enforce the same rule: the caller must be **the project's customer** or an **ADMIN**. Attempting to access another customer's project returns `403 FORBIDDEN_ACCESS`.
