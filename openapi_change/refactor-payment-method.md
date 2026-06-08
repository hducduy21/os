# Refactor: Payment Method — Budget & Admin-Quoted Pricing

**Date:** 2026-06-05
**Version bump:** `2.0.0` → `2.1.0`

---

## Summary

Replaced the fixed-tier `PackageType` (STARTER / STANDARD / PREMIUM) pricing model with a
negotiated pricing flow:

1. Customer submits a project with an optional `budget` field.
2. Admin reviews the submission and sets the final quoted `price` via a new endpoint.
3. Setting the price auto-creates the 50% deposit invoice.

---

## Breaking Changes

### Removed: `PackageType` enum

The `PackageType` schema (`STARTER`, `STANDARD`, `PREMIUM`) has been removed entirely.

| Before | After |
|--------|-------|
| Customer chose a fixed package tier at order time | Customer provides an optional budget estimate |
| Price was resolved from the package tier on the backend | Admin manually sets the price after reviewing the project |

### `POST /api/projects` — `CreateProjectRequest`

| Field | Change |
|-------|--------|
| `packageType` (**required**) | **Removed** |
| `budget` | **Added** — optional `decimal`, customer's estimated budget |

Required fields updated: `[name, type, description]` (was `[name, type, packageType, description]`).

**Before:**
```json
{
  "name": "My Site",
  "type": "MARKETING",
  "packageType": "STANDARD",
  "description": "..."
}
```

**After:**
```json
{
  "name": "My Site",
  "type": "MARKETING",
  "description": "...",
  "budget": 2000.00
}
```

### `ProjectSummaryResponse` / `ProjectDetailResponse`

| Field | Change |
|-------|--------|
| `packageType` | **Removed** |
| `budget` | **Added** — nullable decimal, customer's stated budget |
| `price` | Now **nullable** — null until admin sets it |

### Deposit invoice no longer auto-created on project creation

Previously, `POST /api/projects` immediately created a `DEPOSIT` invoice for 50% of the
package price. This no longer happens — the invoice is created when admin sets the price.

---

## New Endpoint

### `PATCH /api/admin/projects/{id}/price`

Admin-only. Sets the quoted price and triggers the 50% deposit invoice.

**Request:**
```json
{ "price": 3000.00 }
```

**Side effects:**
- Sets `price` on the project record.
- Creates a `DEPOSIT` invoice for 50% of the price (due in 14 days).
- Logs a `Price set to <amount>` activity entry on the project.

**Response:** `200 OK` with updated `ProjectSummaryResponse`.

---

## Migration Notes

- Liquibase migration `015-add-budget-remove-package-type.xml`:
  - Adds `budget DECIMAL(12,2)` column (nullable) to `projects`.
  - Drops `package_type` column from `projects`.
- Existing projects with a `package_type` value will lose that data after migration.
  Their `price` field is preserved; only the tier label is gone.
