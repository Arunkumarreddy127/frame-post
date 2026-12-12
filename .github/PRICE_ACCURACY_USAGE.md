# Using Price Accuracy Flags

## Overview
The price accuracy flag helps distinguish between verified prices, estimates, and prices that haven't been set yet. This guide shows how to use the feature.

## Admin UI Usage

### Viewing Prices
When viewing the cost catalogue in the admin UI, each price cell displays with a colored border indicating its accuracy status:

```
┌─────────────────────────────────────────┐
│ Model Selection Price Grid              │
├─────────────────────────────────────────┤
│                    │ 1024x1024 │ 1024x1536 │
├────────────────────┼───────────┼──────────┤
│ low    │ $0.025   │ $0.030   │
│        │ [Accurate▼] │ [Estimate▼] │
├────────────────────┼───────────┼──────────┤
│ high   │ $0.040   │ (empty)  │
│        │ [Estimate▼] │ [No Price▼] │
└────────────────────┴───────────┴──────────┘

Legend:
  🟢 Green border  = ACCURATE   (Verified price)
  🟡 Yellow border = ESTIMATE   (Provisional price)
  🔴 Red border    = NO_PRICE   (Missing price)
```

### Editing Prices
1. **Click the input field** to edit the price amount
2. **Click the dropdown** to select the accuracy level:
   - **Accurate**: Price has been verified with the provider
   - **Estimate**: Price is a rough estimate pending verification
   - **No Price**: No price has been set (TBD)
3. **Save** to persist changes

### Color-Coded Visual Feedback
- **Green border** (`accurate` class): Use for prices you've verified
- **Yellow border** (`estimate` class): Use for prices you're unsure about
- **Red border** (`no-price` class): Use for combinations that need pricing

## API Integration

### Requesting Prices
When clients call the API to get a price estimate, they receive:

```json
{
  "catalogKey": "gpt-image",
  "dimensions": {
    "model": "gpt-image-2.5-flare",
    "size": "auto",
    "quality": "low",
    "hasAttachment": "false"
  },
  "unitUsd": "0.0425",
  "count": 2,
  "totalUsd": "0.085",
  "priceAccuracy": "ACCURATE"
}
```

### Handling Accuracy in UI
Your frontend can use the `priceAccuracy` field to:

**JavaScript Example:**
```javascript
const price = await getEstimate(params);

// Show different UI based on accuracy
if (price.priceAccuracy === "ACCURATE") {
  // Show price with confidence
  displayPrice(price, { style: "confirmed" });
} else if (price.priceAccuracy === "ESTIMATE") {
  // Show price with warning
  displayPrice(price, { style: "warning", badge: "Estimate" });
} else if (price.priceAccuracy === "NO_PRICE") {
  // Show "TBD" or contact support
  displayPrice(price, { style: "error", text: "Contact Support" });
}
```

**React Example:**
```jsx
function PriceDisplay({ price }) {
  const accuracyStyles = {
    ACCURATE: { color: "#2ea043", label: "Verified" },
    ESTIMATE: { color: "#d4a574", label: "Estimate" },
    NO_PRICE: { color: "#da3633", label: "TBD" }
  };
  
  const style = accuracyStyles[price.priceAccuracy];
  
  return (
    <div style={{ borderColor: style.color, borderWidth: "2px" }}>
      <span>${price.unitUsd}</span>
      <badge>{style.label}</badge>
    </div>
  );
}
```

## Admin Best Practices

### When to Mark as ACCURATE
- ✅ Price confirmed with the provider's current pricing
- ✅ Price tested and validated in production
- ✅ Price is part of a formal contract

### When to Mark as ESTIMATE
- ⚠️ Price is based on historical data
- ⚠️ Price is calculated from similar services
- ⚠️ Price is pending official provider confirmation
- ⚠️ Price may change soon

### When to Mark as NO_PRICE
- ❌ Combination hasn't been priced yet
- ❌ Waiting for provider to publish pricing
- ❌ Pricing is to be determined by customer

## MongoDB Storage
Prices are stored in MongoDB with the accuracy flag:

```javascript
db.cost_catalog_entries.findOne()
// {
//   "_id": "5f4a7c1e2b3c4d5e6f7g8h9i",
//   "catalogKey": "gpt-image",
//   "dimensionsKey": "model=gpt-image-2.5-flare|size=auto|quality=low|hasAttachment=false",
//   "dimensions": {
//     "model": "gpt-image-2.5-flare",
//     "size": "auto",
//     "quality": "low",
//     "hasAttachment": "false"
//   },
//   "amountUsd": {
//     "$numberDecimal": "0.0425"
//   },
//   "priceAccuracy": "ACCURATE",
//   "updatedBy": "admin@example.com",
//   "updatedAt": {"$date": "2026-12-12T01:30:06.469Z"}
// }
```

## Future Enhancements

The accuracy flag can enable:

1. **Automatic Warnings**
   - Show warning badge for ESTIMATE prices
   - Request confirmation from admins on old estimates

2. **Pricing Automation**
   - Trigger automatic price lookups for NO_PRICE items
   - Alert when prices are approaching expiry

3. **Analytics**
   - Track pricing accuracy over time
   - Identify which combinations need attention
   - Generate pricing audit reports

4. **Bulk Operations**
   - Change accuracy for entire dimension groups
   - Bulk downgrade estimates to NO_PRICE if outdated

5. **Approval Workflow**
   - Require approval to change ESTIMATE to ACCURATE
   - Log all accuracy changes with reasoning

## Troubleshooting

### "Accuracy not saved"
- Check that the dropdown was updated (look for dirty indicator)
- Verify no validation errors in the price field
- Try refreshing the page and re-entering

### "All prices show as ESTIMATE"
- This is the default for new prices
- Existing prices were migrated with ESTIMATE status
- Manually verify and update to ACCURATE as needed

### "Red border but price is set"
- Red border means NO_PRICE, not error
- If you set a price, it should be ACCURATE or ESTIMATE
- Check the dropdown to ensure it was saved
