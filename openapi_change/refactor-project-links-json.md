# Refactor: Project links → one `links` JSON object

**Date:** 2026-09-25
**Version bump:** `2.7.0` → `2.8.0`

---

## Summary

The four flat link fields of a project (`designLink`, `documentsLink`, `repoLink`,
`meetingLink`) are now grouped into one `links` object. In the database they are stored in
one JSON column, `projects.links`.

```json
{
  "links": {
    "designLink": "https://www.figma.com/file/abc123/yume-studio",
    "documentsLink": "https://yumestudio.notion.site/project-docs",
    "repoLink": "https://github.com/yumestudio/marketing-site",
    "meetingLink": "https://meet.google.com/abc-defg-hij",
    "boardLink": "https://yumestudio.atlassian.net/jira/software/projects/YS/boards/1"
  }
}
```

## New link: `boardLink`

`ProjectLinks.boardLink` holds the task board URL (e.g. Jira, Trello). It can be set through
both PATCH endpoints and is returned in `ProjectDetailResponse.links`.

## Breaking Changes

| Payload | Before | After |
|---------|--------|-------|
| `PATCH /api/projects/{id}/links` | `UpdateProjectLinksRequest` | body is a `ProjectLinks` object — same flat keys, e.g. `{"repoLink": "..."}` (no change for clients) |
| `PATCH /api/admin/projects/{id}` — `UpdateProjectRequest` | flat link fields | `links: ProjectLinks` |
| `ProjectDetailResponse` | flat link fields | `links: ProjectLinks` (null when no link was ever set) |

Merge rules are unchanged. Only non-null keys inside `links` are applied. A key that is left
out keeps its current value.

## Data Migration

Liquibase changeset `030-merge-project-links-into-json` drops `design_link`, `documents_link`,
`repo_link`, and `meeting_link` and adds the `links` column (`JSONB` on PostgreSQL).
**All existing link data is removed.** The changeset has no rollback.

## Frontend Action Required

- Read links from `project.links.*` instead of `project.designLink` and the other flat fields.
- `PATCH /api/admin/projects/{id}`: wrap the link fields in `links`.
- `PATCH /api/projects/{id}/links`: body is unchanged — send the link keys at the top level.
