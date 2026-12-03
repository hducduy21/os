# Feature: Event-driven project activity with field changes

**Date:** 2026-09-29
**Version bump:** `2.9.0` → `2.10.0`

---

## Summary

Project activity is no longer written inside the request's transaction. Each action publishes a
`ProjectActivityEvent`; a listener saves the activity **asynchronously, after the transaction
commits** (`activity-` thread pool). A failed or rolled-back action never leaves an activity, and a
failure while saving an activity never fails the user's request.

The admin project update (`PATCH /api/admin/projects/{id}`) now stores **which fields changed, with
old and new values**. Every other activity is unchanged and has `changes: null`.

## New: `ActivityFieldChange`

```json
{ "field": "links.repoLink", "oldValue": null, "newValue": "https://github.com/acme/site" }
```

Values are strings. Nested JSON fields use a dotted path (`entity.phone`, `links.boardLink`).
Numbers drop trailing zeros (`2000.00` → `2000`); `features` is a comma-separated list.

Tracked fields: `name`, `type`, `description`, `features`, `currentWebsiteUrl`, `entity.*`, `timeline`,
`budget`, `budgetCurrency`, `styleDescription`, `styleReferenceUrl`, `expectedUsers`, `contractType`, `nda`,
`links.*`, `status`, `dueDate` — i.e. every field `UpdateProjectRequest` can set.

## Response changes (additive)

| Schema | Change |
|--------|--------|
| `ProjectActivityResponse` | new `changes: ActivityFieldChange[]` (set only on "Project details updated", otherwise null) |
| `AdminActivityResponse` | new `changes: ActivityFieldChange[]` (set only on "Project details updated", otherwise null) |

Returned by `GET /api/projects/{id}/activity`, `ProjectDetailResponse.recentActivity` and the admin dashboard `recentActivity`.

## Which actions record changes

| Action | `changes` |
|--------|-----------|
| `PATCH /api/admin/projects/{id}` ("Project details updated") | every changed field; **no activity if nothing changed** |
| Every other activity (links update, price, stage, lead, invoices, references, project created) | `null` |

## Behaviour notes for the frontend

- The activity appears a moment **after** the mutating request returns. The `recentActivity` in that
  same response (e.g. from `PATCH /api/admin/projects/{id}`) does **not** yet include the new entry —
  refetch `GET /api/projects/{id}/activity` (or the detail) to show it.
- The frontend never creates activities; there is still no endpoint for that.

## Database

Migration `034-add-project-activity-changes`: new nullable JSON column `project_activities.changes`.
