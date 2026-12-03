# Refactor: Project entity info → one `entity` JSON column

**Date:** 2026-09-29
**Version bump:** none (no API contract change)

---

## Summary

The seven flat `entity_*` columns of `projects` are replaced by one JSON column,
`projects.entity`. This is a storage-only change. The API still uses the same flat fields.

```json
{
  "type": "small",
  "name": "Yume Studio",
  "phone": "+84901234567",
  "email": "hello@yumestudio.vn",
  "address": "12 Nguyen Hue, District 1, HCMC",
  "taxId": "0312345678",
  "timezone": "Asia/Ho_Chi_Minh"
}
```

| Old column | JSON key | API field (unchanged) |
|------------|----------|-----------------------|
| `entity_type` | `type` | `entityType` |
| `entity_name` | `name` | `entityName` |
| `entity_phone` | `phone` | `entityPhone` |
| `entity_email` | `email` | `entityEmail` |
| `entity_address` | `address` | `entityAddress` |
| `entity_tax_id` | `taxId` | `entityTaxId` |
| `entity_timezone` | `timezone` | `entityTimezone` |

## Breaking Changes

None. `CreateProjectRequest`, `UpdateProjectRequest`, and `ProjectDetailResponse` keep their
flat `entityXxx` fields. In `PATCH /api/admin/projects/{id}`, only the non-null `entityXxx`
fields are applied, as before.

## Data Migration

Liquibase file `031-merge-project-entity-into-json.xml`:

1. `031-add-project-entity-json` adds `entity` (`JSONB` on PostgreSQL).
2. `031-migrate-project-entity-data` (PostgreSQL only) copies existing `entity_*` values into
   `entity`. Null keys are left out. A row where every value is null keeps `entity` as NULL.
3. `031-drop-project-entity-columns` drops the seven `entity_*` columns.

**Existing data is kept.** The changesets have no rollback.

## Frontend Action Required

None.
