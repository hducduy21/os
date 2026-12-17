# Refactor: Project Timeline — `FLEX` → `ORIVO_ESTIMATE`

**Date:** 2026-09-24

---

## Summary

The `FLEX` value of the `ProjectTimeline` enum has been replaced by `ORIVO_ESTIMATE`.
Choosing it means the customer has no fixed deadline and the Orivo team estimates the
delivery timeline.

## Breaking Changes

### `ProjectTimeline` enum

| Before | After |
|--------|-------|
| `URGENT`, `FLEX`, `LONG_TERM` | `URGENT`, `ORIVO_ESTIMATE`, `LONG_TERM` |

Affected payloads:
- `POST /api/projects` — `CreateProjectRequest.timeline`: sending `FLEX` is now rejected with 400; send `ORIVO_ESTIMATE` instead.
- `ProjectDetailResponse.timeline` — returns `ORIVO_ESTIMATE` where it previously returned `FLEX`.

## Data Migration

Liquibase changeset `028-rename-timeline-flex-to-orivo-estimate` updates all existing
`projects.timeline = 'FLEX'` rows to `'ORIVO_ESTIMATE'` (rollback included).

## Frontend Action Required

Replace every `FLEX` option/label in the timeline selector and any enum mappings with `ORIVO_ESTIMATE`.
