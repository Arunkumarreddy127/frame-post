# Price Accuracy Flag - Updated to Remove NO_PRICE Option

## Summary of Changes
Removed the `NO_PRICE` option from the price accuracy flag. Now only two options are available:
- **ACCURATE**: Price has been verified with the provider
- **ESTIMATE**: Price is a rough estimate pending verification

## Updated Color Scheme
- 🟢 **Green border** (`accurate` class): Verified, accurate price
- 🟡 **Yellow border** (`estimate` class): Provisional price, estimate

Red border styling has been removed.

## Files Modified

### Backend
1. **CostCatalogEntry.java**
   - Updated `PriceAccuracy` enum to only have `ACCURATE` and `ESTIMATE`

2. **CostCatalogService.java**
   - Updated `estimate()` method to default unpriced combinations to `ESTIMATE` instead of `NO_PRICE`

### Frontend
1. **CostCatalogPage.tsx**
   - Updated `PriceAccuracy` type to `"ACCURATE" | "ESTIMATE"`
   - Updated border class logic to only map to `accurate` or `estimate`
   - Removed "No Price" option from dropdown select

2. **styles.css**
   - Removed `.price-cell.no-price { border-color: #da3633; }` rule

## Verification
✅ Backend compiles successfully
✅ All tests pass
✅ Frontend TypeScript check passes
✅ Frontend builds successfully

## Admin UI Impact
When editing prices in the admin interface:
- Price cells now display with either green (accurate) or yellow (estimate) borders
- Dropdown menu shows only two options: "Accurate" and "Estimate"
- Unpriced combinations default to "Estimate" for new entries
