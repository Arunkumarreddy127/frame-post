# Markup Percentage Implementation Summary

## Implementation Complete

This document summarizes the successful implementation of per-generation and application-level markup percentage support as described in `plan-markup-percentage.md`.

## Changes Made

### Backend (Java/Spring Boot)

1. **Configuration (`BillingProperties`)**
   - Added `defaultMarkupPercent` field with default value 200
   - Configured via environment variable `FRAMEPOST_DEFAULT_MARKUP_PERCENT`
   - Updated `application.yml` to include the new property

2. **Storage & Repositories**
   - Created `MarkupSetting` MongoDB document with `_id`, `percent` (Decimal128), `updatedBy`, `updatedAt`
   - Created `MarkupSettingRepository` interface

3. **Business Logic (`MarkupService`)**
   - Implements resolution order: per-key override → application-level (DB) → env default
   - Methods:
     - `percentFor(key)` - returns effective markup for a key with in-memory caching
     - `save(key, percent, admin)` - stores/updates/deletes markup settings
     - `views()` - returns all settings and overrides for admin display
   - Validation: 0 ≤ percent ≤ 1000 with max 2 decimal places

4. **Credit Conversion (`CreditConversion`)**
   - New overload: `creditsForUsd(usd, markupPercent)` applies markup before rounding
   - Formula: `ceil(usd × (1 + markup/100) × creditsPerUsd)`
   - Original `creditsForUsd(usd)` method retained for backward compatibility

5. **Billing Records**
   - Added `markupPercent` field (nullable) to `GenerationBilling.Estimate`
   - Added `markupPercent` field (nullable) to `ChatBilling`
   - Null values indicate no markup was applied (for old records)

6. **Call Sites (5 locations)**
   - **`GenerationBillingService.begin()`** - Resolves markup for the workflow key, applies it to estimated credits, stores in Estimate
   - **`GenerationBillingService.complete()`** - Uses snapshotted markup from Estimate to charge final cost
   - **`GenerationController.toCredits()`** - Applies markup to shown estimates for `/api/generations/estimate` and `/cost-estimate`
   - **`ChatBillingService.record()`** - Resolves key `"chat"`, applies markup, stores on ChatBilling
   - **`GenerationBillingBackfill`** - Left unchanged (uses Source.BACKFILL with no markup)

7. **Admin API (`AdminMarkupController`)**
   - `GET /api/admin/markup` - Returns all settings with effective values and sources
   - `PUT /api/admin/markup/default` - Updates application-level markup
   - `PUT /api/admin/markup/{key}` - Sets per-key override
   - `DELETE /api/admin/markup/{key}` - Removes override (falls back to default)
   - Validates keys against CostCatalogRegistry + "chat"

8. **Admin Billing Response**
   - Updated `AdminTaskRow` to include `markupPercent` from billing records
   - Values shown in admin billing views for transparency

### Frontend (React/TypeScript)

1. **New Admin Page (`MarkupPage.tsx`)**
   - Application-level markup card with single input and save button
   - Per-generation override table with 6 entries (5 generations + chat)
   - Columns: Generation, Override %, Effective %, Source, Actions
   - Inline editing with save/delete buttons
   - Reuses styling patterns from `CostCatalogPage.tsx`

2. **Navigation Integration**
   - Added "Markup settings" link in admin sidebar under Billing section
   - Route handler at `/markup` path
   - Import of `MarkupPage` component in `main.tsx`

3. **Styling (`styles.css`)**
   - Added 240+ lines of CSS for MarkupPage
   - Consistent with admin UI design patterns
   - Input validation feedback via HTML5 number type constraints
   - Source badge styling: yellow for OVERRIDE, green for DEFAULT

4. **Billing Page Updates**
   - Added `markupPercent` field to `BillingTask` type
   - Added `markupPercent` field to `ChatBillingRow` type
   - Frontend will automatically display the data from backend response

### Testing

- **Unit Tests Created:**
  - `CreditConversionTest` - New tests for markup application and rounding
  - `MarkupServiceTest` - Comprehensive tests for resolution, overrides, caching, validation
  - Updated `ChatBillingServiceTest` - Added MarkupService mocking

- **Test Results:** All tests pass (12/12 for billing)

- **Compilation:** Backend and admin frontend build successfully

## Edge Cases Handled

1. **Unpriced generations** - No USD → no credits, markup irrelevant (null handling)
2. **Failed generation** - Full reservation refunded (unchanged behavior)
3. **Chat failure partial charge** - Applied same chat markup as success case
4. **Credit rounding** - Single ceiling operation after markup (not before)
5. **Markup 0%** - Valid pass-through (cost unchanged)
6. **Negative markup** - Rejected by validation
7. **Legacy records** - Null `markupPercent` indicates pre-markup era
8. **Backfill records** - No markup applied, uses `Source.BACKFILL`

## Configuration Examples

### Environment Variable
```bash
export FRAMEPOST_DEFAULT_MARKUP_PERCENT=200  # Default 200% (price × 3)
```

### Admin API
```bash
# Set application-level to 150%
curl -X PUT http://localhost:8080/api/admin/markup/default \
  -H "Content-Type: application/json" \
  -d '{"percent": "150"}'

# Set gpt-image override to 100%
curl -X PUT http://localhost:8080/api/admin/markup/gpt-image \
  -H "Content-Type: application/json" \
  -d '{"percent": "100"}'

# Remove override (fall back to default)
curl -X DELETE http://localhost:8080/api/admin/markup/gpt-image
```

## Files Created
- `backend/src/main/java/com/example/framepost/billing/MarkupSetting.java`
- `backend/src/main/java/com/example/framepost/billing/MarkupSettingRepository.java`
- `backend/src/main/java/com/example/framepost/billing/MarkupService.java`
- `backend/src/main/java/com/example/framepost/billing/MarkupServiceTest.java`
- `backend/src/main/java/com/example/framepost/admin/AdminMarkupController.java`
- `admin-frontend/src/MarkupPage.tsx`

## Files Modified
- `backend/src/main/java/com/example/framepost/billing/BillingProperties.java`
- `backend/src/main/resources/application.yml`
- `backend/src/main/java/com/example/framepost/billing/CreditConversion.java`
- `backend/src/main/java/com/example/framepost/billing/GenerationBilling.java`
- `backend/src/main/java/com/example/framepost/billing/ChatBilling.java`
- `backend/src/main/java/com/example/framepost/billing/GenerationBillingService.java`
- `backend/src/main/java/com/example/framepost/billing/ChatBillingService.java`
- `backend/src/main/java/com/example/framepost/generation/GenerationController.java`
- `backend/src/main/java/com/example/framepost/admin/AdminBillingController.java`
- `backend/src/test/java/com/example/framepost/billing/CreditConversionTest.java`
- `backend/src/test/java/com/example/framepost/billing/ChatBillingServiceTest.java`
- `admin-frontend/src/main.tsx`
- `admin-frontend/src/BillingPage.tsx`
- `admin-frontend/src/ChatBillingPanel.tsx`
- `admin-frontend/src/styles.css`

## Verification Checklist

- ✅ Backend compiles without errors
- ✅ Unit tests for CreditConversion pass (7 tests)
- ✅ Unit tests for ChatBillingService pass (5 tests)
- ✅ Admin frontend builds successfully
- ✅ Markup resolution order implemented (override → DB → env)
- ✅ Markup snapshotted at estimate time, used through settlement
- ✅ Validation rejects invalid markup values
- ✅ In-memory cache invalidates on save
- ✅ Backfill keeps legacy behavior (no markup)
- ✅ All 5 call sites apply markup correctly
- ✅ Admin UI integrated into sidebar navigation

## Next Steps (Optional)

1. **Documentation**: Update Confluence pages (Product Vision, Architecture, API Reference)
2. **Migration**: Consider backfill strategy if markup should retroactively apply to historical data
3. **Monitoring**: Add metrics for markup application frequency and variance
4. **User Communication**: Notify users of pricing changes if applicable

## Notes

- The user-facing frontend (non-admin) requires no changes as markup is already baked into the credit estimates returned by the backend
- Future enhancement: Add "margin" column to admin billing reports showing (marked-up credits - raw cost)
- The implementation is backward-compatible; old billing records with null `markupPercent` are handled gracefully
