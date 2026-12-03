# Refactor: Project features → free-text string array

**Date:** 2026-09-29
**Version bump:** `2.8.0` → `2.9.0`

---

## Summary

Project features are no longer a fixed enum (`ProjectFeature`). Each feature is now a free-text
string, so customers can add their own features. In the database, features are stored in one
JSON array column, `projects.features`. The `project_features` table is removed.

```json
{
  "features": ["CONTACT", "Blog", "Online booking with deposit"]
}
```

## Breaking Changes

| Payload | Before | After |
|---------|--------|-------|
| `POST /api/projects` — `CreateProjectRequest.features` | `ProjectFeature[]` (enum) | `string[]` |
| `PATCH /api/admin/projects/{id}` — `UpdateProjectRequest.features` | `ProjectFeature[]` (enum) | `string[]` |
| `ProjectDetailResponse.features` | `ProjectFeature[]` (enum, unordered) | `string[]` (order kept as submitted, never null) |

Rules:

- Each entry is trimmed. Blank entries and duplicates (exact match after trim) are dropped. The
  first-seen order is kept.
- Create: leaving out `features` stores an empty array.
- Admin update: `null` / left out means no change. Any array, even `[]`, replaces the whole list.
- The `ProjectFeature` enum is removed from the schema.

## Data Migration

Liquibase changeset `032-merge-project-features-into-json` adds `projects.features`
(`JSONB` on PostgreSQL, default `[]`), copies the existing `project_features` rows into it, and
drops the `project_features` table. Existing projects keep their old enum names as strings
(e.g. `"BLOG"`, `"SOCIAL_LOGIN"`). The changeset has no rollback.

## Frontend Action Required

- Send `features` as a plain string array. Let users type their own features next to any
  suggested presets.
- Keep the old enum list only as UI suggestions. Map an old enum name (e.g. `"SOCIAL_LOGIN"`) to a
  display label if you want, and show any other string as-is.
- Do not rely on enum validation. The backend accepts any non-blank string.
