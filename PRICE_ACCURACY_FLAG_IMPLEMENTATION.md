# Price Accuracy Flag Implementation

## Overview
Added a `priceAccuracy` flag to all prices in the cost catalogue. This flag identifies whether a price is **accurate**, an **estimate**, or has **no price** (TBD). The flag is used to improve UI behavior and provide visual indicators to users about price reliability.

## Changes Summary

### Backend (Java/Spring Boot)

#### 1. CostCatalogEntry Model
**File:** `backend/src/main/java/com/example/framepost/cost/CostCatalogEntry.java`

- Added new field: `PriceAccuracy priceAccuracy`
- Defined enum `PriceAccuracy` with three values:
  - `ACCURATE`: Price is verified and accurate
  - `ESTIMATE`: Price is an estimate pending verification
  - `NO_PRICE`: Price is not set (TBD)
- Default value: `ESTIMATE` (for backward compatibility)
- Changes to record constructor with default handling

#### 2. CostCatalogService
**File:** `backend/src/main/java/com/example/framepost/cost/CostCatalogService.java`

Updated DTOs and methods:

**EntryView (DTO):**
- Added `priceAccuracy: PriceAccuracy` field
- Updated `from()` method to map `priceAccuracy` from entry

**EntryUpdate (DTO):**
- Added `priceAccuracy: PriceAccuracy` parameter
- Used for receiving accuracy flag from admin UI on save

**CatalogPrice (DTO):**
- Added `priceAccuracy: PriceAccuracy` field
- Returned to clients to show pricing confidence level

**save() method:**
- Now handles `priceAccuracy` from each `EntryUpdate`
- Defaults to `ESTIMATE` if not provided
- Considers accuracy changes as modifications (triggers update)
- Saves accuracy flag with each price entry

**estimate() method:**
- Now returns `priceAccuracy` in `CatalogPrice` response
- Returns `NO_PRICE` when combination is unpriced

#### 3. Tests
**Files:**
- `backend/src/test/java/com/example/framepost/cost/CostCatalogServiceTest.java`
- `backend/src/test/java/com/example/framepost/generation/GenerationServiceTest.java`

- Updated all `CostCatalogEntry` instantiations to include `priceAccuracy` parameter
- Tests pass successfully with new flag

### Frontend (React/TypeScript)

#### 1. CostCatalogPage Component
**File:** `admin-frontend/src/CostCatalogPage.tsx`

**Type definitions:**
- Added `PriceAccuracy` type: `"ACCURATE" | "ESTIMATE" | "NO_PRICE"`
- Updated `CostEntry` to include `priceAccuracy: PriceAccuracy`
- Added `CostDraft` type to hold both amount and accuracy in draft state

**State management:**
- Changed `drafts` from `Record<string, string>` to `Record<string, CostDraft>`
- Each draft now stores both price amount and accuracy flag

**Helper functions:**
- `amountOf()`: Extracts amount from draft or entry
- `accuracyOf()`: Extracts accuracy from draft or entry (defaults to `ESTIMATE`)
- `isDirty()`: Checks if amount or accuracy changed
- `updateAmount()`: Updates amount while preserving current accuracy
- `updateAccuracy()`: Updates accuracy while preserving current amount

**UI changes:**
- Each price cell now contains:
  - Input field for price amount
  - Dropdown select for accuracy flag
- Cells have CSS classes based on accuracy (`accurate`, `estimate`, `no-price`)
- Color-coded borders:
  - Green (`accurate` class): Verified prices
  - Yellow (`estimate` class): Provisional prices
  - Red (`no-price` class): Missing prices
- Accuracy select sent to backend on save

#### 2. CSS Styling
**File:** `admin-frontend/src/styles.css`

Added new styles:

```css
.price-cell {
  border: 2px solid transparent;
}
.price-cell.accurate {
  border-color: #2ea043;  /* Green */
}
.price-cell.estimate {
  border-color: #d4a574;  /* Yellow/Gold */
}
.price-cell.no-price {
  border-color: #da3633;  /* Red */
}
.price-input-group {
  display: flex;
  flex-direction: column;
  gap: 0.2rem;
}
.accuracy-flag {
  width: 100%;
  padding: 0.2rem 0.3rem;
  font-size: 0.7rem;
  border: 1px solid #d0d7de;
}
```

## User Experience

### Admin Interface
1. **View prices:** Each price cell displays with colored border indicating accuracy
   - Green border: Accurate, verified price
   - Yellow border: Estimate, pending verification
   - Red border: No price set (TBD)

2. **Edit prices:** Admins can:
   - Change the amount
   - Change the accuracy flag using dropdown
   - Both changes are marked as "dirty" and tracked for saving

3. **Save changes:** When saving, both amount and accuracy are sent to the backend

### API Response
Clients calling `/api/admin/cost-catalog/catalogs/{key}/entries` receive:
```json
{
  "dimensions": {"model": "gpt-image-2.5-flare", "size": "auto"},
  "dimensionsKey": "model=gpt-image-2.5-flare|size=auto",
  "amountUsd": "0.0425",
  "priceAccuracy": "ACCURATE",
  "updatedBy": "admin@example.com",
  "updatedAt": "2026-12-12T01:30:06.469+05:30"
}
```

Estimation responses include accuracy level for UI rendering.

## Migration Notes

### Database (MongoDB)
- Existing price entries will default to `ESTIMATE` when loaded
- No migration script needed; Java record canonicalization handles defaults
- New entries require the `priceAccuracy` field

### Backward Compatibility
- Frontend TypeScript types are updated and enforced
- Backend DTOs require the accuracy field
- Clients must send `priceAccuracy` when creating/updating prices
- Admin UI automatically handles defaults

## Benefits

1. **Transparency:** Users can see which prices are verified vs. estimates
2. **UI Guidance:** Color coding provides instant visual feedback
3. **Data Quality:** Admins can track pricing confidence
4. **Future Features:** Flag can enable:
   - Warnings for estimate prices
   - Automatic pricing lookups for missing prices
   - Pricing verification workflows
   - Analytics on pricing confidence

## Files Modified
- Backend:
  - `backend/src/main/java/com/example/framepost/cost/CostCatalogEntry.java`
  - `backend/src/main/java/com/example/framepost/cost/CostCatalogService.java`
  - `backend/src/test/java/com/example/framepost/cost/CostCatalogServiceTest.java`
  - `backend/src/test/java/com/example/framepost/generation/GenerationServiceTest.java`

- Frontend:
  - `admin-frontend/src/CostCatalogPage.tsx`
  - `admin-frontend/src/styles.css`

## Testing

✅ All backend tests pass:
- CostCatalogServiceTest: All 4 tests passing
- GenerationServiceTest: Updated with new entry constructor
- Full Maven build successful

✅ Frontend build successful:
- TypeScript compilation: No errors
- Vite build: Successful

## Next Steps (Optional)

Consider implementing:
1. UI warnings when viewing prices marked as "ESTIMATE"
2. Automatic accuracy downgrade if a price hasn't been verified in X days
3. Analytics dashboard showing pricing accuracy over time
4. API endpoint to filter prices by accuracy level
5. Bulk accuracy flag updates for related prices
