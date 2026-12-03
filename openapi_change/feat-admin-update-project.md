# Feature: Admin Partial Project Update

**Date:** 2026-09-25
**Version bump:** `2.6.0` → `2.7.0`

---

## Summary

Admins can edit any project's data with one partial-update endpoint.

## New endpoint: `PATCH /api/admin/projects/{id}`

Admin only. Every field in the body is optional. Fields that are null or left out are not changed.
`features`, when provided, replaces the whole set. Returns `ProjectDetailResponse`.

Editable fields: `entityType`, `entityName`, `entityPhone`, `entityEmail`, `entityAddress`,
`entityTaxId`, `entityTimezone`, `name`, `type`, `description`, `timeline`, `budget`,
`budgetCurrency`, `currentWebsiteUrl`, `styleDescription`, `styleReferenceUrl`, `features`,
`expectedUsers`, `contractType`, `nda`, `links` (only its non-null keys are applied), `status`, `dueDate`.

Not editable here (they have their own endpoints and rules): `stage`, `price`, `lead`.

```json
{ "name": "Yume Studio · Marketing site v2", "dueDate": "2026-12-31" }
```

| Error | Status | When |
|-------|--------|------|
| `INVALID_CONTRACT_TYPE` | 400 | `contractType` is not `FIXED_PRICE` |
| `PROJECT_NOT_FOUND` | 404 | unknown project ID |
