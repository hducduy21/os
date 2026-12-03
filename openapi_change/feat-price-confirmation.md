# Feature: Customer Price Confirmation

**Date:** 2026-09-24
**Version bump:** `2.5.0` → `2.6.0`

---

## Summary

The admin's price estimate now has to be confirmed by the customer before the deposit invoice is issued.

1. New projects start as `ESTIMATING`.
2. Admin sets the price via `PATCH /api/admin/projects/{id}/price` → `WAITING_CONFIRMATION`.
3. Customer answers via the new `POST /api/projects/{id}/price-confirmation`:
   - `CONFIRMED` → the 50% deposit invoice is created and the price is locked.
   - `RE_ESTIMATE` → the admin revises the price (step 2 again, back to `WAITING_CONFIRMATION`).

## New: `PriceConfirmationStatus`

| Value | Meaning |
|-------|---------|
| `ESTIMATING` | Admin has not finished the estimate yet (default) |
| `WAITING_CONFIRMATION` | Admin set or revised the price; waiting for the customer |
| `CONFIRMED` | Customer accepted; deposit invoice issued |
| `RE_ESTIMATE` | Customer asked the admin to re-estimate |

## New endpoint: `POST /api/projects/{id}/price-confirmation`

Customer only (must own the project). Only allowed while status is `WAITING_CONFIRMATION`.

```json
{ "status": "CONFIRMED" }
```

`status` — required, `CONFIRMED` or `RE_ESTIMATE`. Returns `ProjectDetailResponse`.

| Error | Status | When |
|-------|--------|------|
| `INVALID_PRICE_CONFIRMATION_STATUS` | 400 | `status` missing or not `CONFIRMED` / `RE_ESTIMATE` |
| `PRICE_NOT_AWAITING_CONFIRMATION` | 409 | no estimate waiting for confirmation |

## Changed

### `GET /api/projects/{id}` — `ProjectDetailResponse`

| Field | Change |
|-------|--------|
| `priceConfirmationStatus` | **Added** — `PriceConfirmationStatus`, never null |

### `PATCH /api/admin/projects/{id}/price` (behavior change)

- **No longer creates the deposit invoice.** It is created when the customer confirms.
- Can be called again to revise the price while the status is `WAITING_CONFIRMATION` or `RE_ESTIMATE`.
- New error: `409 PRICE_ALREADY_CONFIRMED` once the customer has confirmed.

### Project `flag`

`UNPAID` is now only raised once the price is `CONFIRMED` (previously: any project with a price).

## Data Migration

Liquibase changeset `029-add-project-price-confirmation-status` adds the non-null
`projects.price_confirmation_status` column (default `ESTIMATING`). Existing projects that already
have a price are set to `CONFIRMED`, because their deposit invoice was already issued under the old flow.

## Frontend Action Required

- `WAITING_CONFIRMATION`: show the estimated price with Confirm / Request re-estimate actions.
- `ESTIMATING` / `RE_ESTIMATE`: show an "estimate in progress" state.
- Admin UI: allow (re-)estimating unless the status is `CONFIRMED`.
