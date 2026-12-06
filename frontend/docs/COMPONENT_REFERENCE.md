# UI Component Reference Guide

## Quick Implementation Guide for Enhanced Generation UI

This guide provides quick-reference examples for implementing the enhanced UI/UX components.

---

## 1. Page Header Component

### Usage
```tsx
<PageHeader 
  title="Create Images with AI"
  description="Transform your imagination into stunning visuals. Use detailed text descriptions to generate images in any style."
  hint="Be specific about style, mood, and composition for the best results."
/>
```

### CSS Classes
```css
.generation-page-header - Main container
.generation-page-title - Page title (1.5rem, bold)
.generation-page-description - Description text
.generation-page-meta - Metadata line (optional)
```

### Example HTML
```html
<div class="generation-page-header">
  <div>
    <h1 class="generation-page-title">Create Images with AI</h1>
    <p class="generation-page-description">
      Transform your imagination into stunning visuals...
    </p>
  </div>
  <div class="generation-status-message generation-status-info">
    <svg><!-- info icon --></svg>
    <span>Be specific about style and mood for best results.</span>
  </div>
</div>
```

---

## 2. Provider Selection Cards

### Usage
```tsx
<div class="generation-provider-selector">
  <label class="generation-provider-label">Select Provider</label>
  <div class="provider-cards">
    {providers.map(provider => (
      <button
        type="button"
        class={`provider-card${isActive ? ' active' : ''}`}
        onClick={() => onSelect(provider)}
      >
        <div class="provider-card-header">
          <span class="provider-name">{provider.label}</span>
          {provider.popular && (
            <span class="provider-badge">POPULAR</span>
          )}
        </div>
        <p class="provider-description">{provider.description}</p>
        <div class="provider-specs">
          <div class="provider-spec-item">
            • {provider.maxAttachments} max attachments
          </div>
        </div>
      </button>
    ))}
  </div>
</div>
```

### Active State Styling
```css
.provider-card.active {
  border-color: #1f6feb;
  background: linear-gradient(135deg, #f6f8fa 0%, #fff 100%);
  box-shadow: 0 4px 16px rgba(31, 111, 235, 0.15);
}

.provider-card.active::before {
  left: 0;
  width: 3px;
  height: 100%;
  background: #1f6feb;
  opacity: 1;
}
```

---

## 3. Textarea with Character Counter

### Usage
```tsx
<div class="generation-prompt-container">
  <div class="generation-prompt-label">
    <span class="generation-prompt-label-text">Your Vision</span>
  </div>
  <div class="generation-prompt-input">
    <textarea
      value={prompt}
      onChange={(e) => setPrompt(e.target.value)}
      placeholder="Describe what you want to see..."
      maxLength={32000}
      rows={8}
    />
    <div class={`generation-prompt-counter${
      prompt.length > 28800 ? ' warning' : ''
    }`}>
      <span>{prompt.length} / 32,000</span>
    </div>
  </div>
</div>
```

### HTML Example
```html
<div class="generation-prompt-container">
  <div class="generation-prompt-label">
    <span class="generation-prompt-label-text">Your Vision</span>
    <span class="generation-prompt-hint">Required</span>
  </div>
  <div class="generation-prompt-input">
    <textarea
      placeholder="Describe what you want to see..."
      rows="8"
    ></textarea>
    <div class="generation-prompt-counter">
      <span>1,250 / 32,000</span>
    </div>
  </div>
</div>
```

### CSS Styles
```css
.generation-prompt-input {
  display: flex;
  flex-direction: column;
  gap: 0.65rem;
  padding: 1rem;
  border: 1px solid #d0d7de;
  border-radius: 0.75rem;
  background: #fff;
  box-shadow: 0 1px 3px rgba(0, 0, 0, 0.04);
}

.generation-prompt-input:focus-within {
  border-color: #1f6feb;
  box-shadow: 0 1px 3px rgba(0, 0, 0, 0.04), 
              0 0 0 2px rgb(31 111 235 / 20%);
}

.generation-prompt-counter.warning {
  color: #bf8700;
  font-weight: 600;
}
```

---

## 4. Form Controls Grid

### Usage - Multiple Select Dropdowns
```tsx
<div class="generation-controls">
  <div class="generation-control">
    <label class="generation-control-label">
      <span>Model</span>
      <span class="generation-control-label-required">*</span>
    </label>
    <div class="generation-select-wrapper">
      <select class="generation-control-field">
        <option value="">Select model...</option>
        <option value="gpt-image-2.5-sunburst">GPT Image 2.5 (Sunburst)</option>
        <option value="gpt-image-2.5-flare">GPT Image 2.5 (Flare)</option>
      </select>
    </div>
  </div>

  <div class="generation-control">
    <label class="generation-control-label">
      <span>Size</span>
    </label>
    <div class="generation-select-wrapper">
      <select class="generation-control-field">
        <option value="1024x1024">1024×1024</option>
        <option value="1024x1792">1024×1792</option>
        <option value="1792x1024">1792×1024</option>
      </select>
    </div>
  </div>

  <div class="generation-control">
    <label class="generation-control-label">
      <span>Quality</span>
    </label>
    <div class="generation-select-wrapper">
      <select class="generation-control-field">
        <option value="standard">Standard</option>
        <option value="hd">HD</option>
      </select>
    </div>
  </div>

  <div class="generation-control">
    <label class="generation-control-label">
      <span>Count</span>
    </label>
    <div class="generation-select-wrapper">
      <select class="generation-control-field">
        <option value="1">1 image</option>
        <option value="2">2 images</option>
        <option value="3">3 images</option>
        <option value="4">4 images</option>
      </select>
    </div>
  </div>
</div>
```

### CSS Grid
```css
.generation-controls {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 12rem), 1fr));
  gap: 1rem;
  width: 100%;
}

@media (max-width: 48rem) {
  .generation-controls {
    grid-template-columns: 1fr;
  }
}
```

---

## 5. File Upload Control

### Usage
```tsx
<div class="generation-control">
  <label class="generation-control-label">
    <span>Reference Images (up to 4)</span>
    <span class="generation-control-label-required">*</span>
  </label>
  <div class="generation-file-control">
    <input
      type="file"
      accept="image/png,image/jpeg,image/webp"
      multiple
    />
    <span class="generation-file-name">
      {selectedFile || 'Choose images...'}
    </span>
    {/* Media source picker buttons */}
  </div>
  
  {/* Thumbnails */}
  <ul class="generation-attachments-list">
    <li class="generation-attachment-item">
      <img src={imageUrl} alt="Reference" />
      <button class="generation-attachment-remove">×</button>
    </li>
  </ul>
</div>
```

### HTML Example
```html
<div class="generation-control">
  <label class="generation-control-label">
    <span>Reference Images (up to 4)</span>
    <span class="generation-control-label-required">*</span>
  </label>
  <div class="generation-file-control">
    <input type="file" accept="image/*" multiple hidden />
    <span class="generation-file-name">
      reference-image.jpg
    </span>
    <button type="button">📎 Attach</button>
    <button type="button">📁 Library</button>
  </div>
</div>

<ul class="generation-attachments-list">
  <li class="generation-attachment-item">
    <img src="/image1.jpg" alt="Reference 1" />
    <button class="generation-attachment-remove">×</button>
  </li>
  <li class="generation-attachment-item">
    <img src="/image2.jpg" alt="Reference 2" />
    <button class="generation-attachment-remove">×</button>
  </li>
</ul>
```

### Thumbnail Styling
```css
.generation-attachments-list {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(6rem, 1fr));
  gap: 0.75rem;
  margin: 0;
  padding: 0;
  list-style: none;
}

.generation-attachment-item {
  position: relative;
  display: flex;
  align-items: center;
  justify-content: center;
  aspect-ratio: 1;
  border: 2px dashed #d0d7de;
  border-radius: 0.6rem;
  background: #f6f8fa;
  overflow: hidden;
  cursor: pointer;
}

.generation-attachment-item:hover {
  border-color: #c9d1d9;
  background: #fff;
}

.generation-attachment-remove {
  position: absolute;
  top: 0;
  right: 0;
  width: 1.5rem;
  height: 1.5rem;
  background: rgba(255, 255, 255, 0.95);
  border: none;
  color: #d1242f;
  cursor: pointer;
  opacity: 0;
  transition: all 0.2s ease;
}

.generation-attachment-item:hover .generation-attachment-remove {
  opacity: 1;
}
```

---

## 6. Status Messages

### Info Message
```html
<div class="generation-status-message generation-status-info">
  <svg width="16" height="16" viewBox="0 0 16 16">
    <!-- Info icon SVG -->
  </svg>
  <span>Tip: Be specific about style and mood for best results.</span>
</div>
```

### Error Message
```html
<div class="generation-status-message generation-status-error">
  <span>Generation failed: Please try again or contact support.</span>
</div>
```

### Success Message
```html
<div class="generation-status-message generation-status-success">
  <svg width="16" height="16"><!-- checkmark icon --></svg>
  <span>Generation completed successfully! Your images are ready.</span>
</div>
```

### CSS Classes
```css
.generation-status-message {
  display: flex;
  align-items: center;
  gap: 0.75rem;
  padding: 1rem;
  border-radius: 0.6rem;
  font-size: 0.9rem;
  line-height: 1.5;
  animation: slideInDown 0.3s ease;
}

.generation-status-info {
  background: #ddf4ff;
  color: #0969da;
  border: 1px solid #b6e3ff;
}

.generation-status-error {
  background: #ffebe6;
  color: #d1242f;
  border: 1px solid #ffcccc;
}

.generation-status-success {
  background: #d3f9d8;
  color: #2ea043;
  border: 1px solid #a3e9c7;
}
```

---

## 7. Submit Button with Loading State

### HTML
```html
<div class="generation-actions">
  <button 
    type="submit" 
    class="generation-submit-button"
    disabled={isGenerating}
  >
    <svg width="16" height="16"><!-- arrow up icon --></svg>
    <span>Generate</span>
  </button>
</div>
```

### With Loading State
```html
<button class="generation-submit-button" disabled>
  <span class="generation-loading">Generating your content...</span>
</button>
```

### CSS
```css
.generation-submit-button {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 0.6rem;
  padding: 0.75rem 1.5rem;
  background: #1f6feb;
  color: #fff;
  border: none;
  border-radius: 0.6rem;
  font-weight: 700;
  font-size: 0.9rem;
  cursor: pointer;
  transition: all 0.2s ease;
  text-transform: uppercase;
  letter-spacing: 0.03em;
}

.generation-submit-button:hover:not(:disabled) {
  background: #0d47a1;
  box-shadow: 0 4px 12px rgba(31, 111, 235, 0.3);
  transform: translateY(-2px);
}

.generation-submit-button:disabled {
  opacity: 0.65;
  cursor: not-allowed;
}

.generation-loading::after {
  content: "";
  display: inline-block;
  width: 0.75rem;
  height: 0.75rem;
  border-radius: 50%;
  background: currentColor;
  animation: pulse 1.5s ease-in-out infinite;
}

@keyframes pulse {
  0%, 100% { opacity: 0.3; }
  50% { opacity: 1; }
}
```

---

## 8. Two-Column Layout (Form + Results)

### HTML Structure
```html
<div class="generation-two-column">
  <!-- Left column: Form -->
  <div>
    <div class="generation-page-header">...</div>
    <form class="generation-form-section">...</form>
  </div>
  
  <!-- Right column: Results -->
  <div>
    <div class="generation-results-panel">
      <h2>Recent Generations</h2>
      <div class="generation-feed">
        <!-- Generation items -->
      </div>
    </div>
  </div>
</div>
```

### Responsive CSS
```css
.generation-two-column {
  display: grid;
  grid-template-columns: 1fr minmax(20rem, 350px);
  gap: 1.5rem;
  max-width: 76rem;
  margin: 0 auto;
}

@media (max-width: 56rem) {
  .generation-two-column {
    grid-template-columns: 1fr;
  }
}
```

---

## 9. Form Section Container

### HTML
```html
<div class="generation-form-section">
  <h2 class="generation-form-section-title">
    <svg width="16" height="16"><!-- icon --></svg>
    Generate
  </h2>
  <p class="generation-form-section-description">
    Configure your generation parameters below.
  </p>
  
  <!-- Form controls -->
  <div class="generation-controls">
    <!-- Controls go here -->
  </div>
  
  <!-- Submit -->
  <div class="generation-actions">
    <button type="submit" class="generation-submit-button">
      Generate
    </button>
  </div>
</div>
```

### CSS
```css
.generation-form-section {
  display: flex;
  flex-direction: column;
  gap: 1rem;
  padding: 1.25rem;
  background: #fff;
  border: 1px solid #d0d7de;
  border-radius: 0.75rem;
  margin-bottom: 1rem;
}

.generation-form-section-title {
  margin: 0 0 0.5rem;
  font-size: 0.95rem;
  font-weight: 700;
  color: #1f2328;
  display: flex;
  align-items: center;
  gap: 0.5rem;
  text-transform: uppercase;
  letter-spacing: 0.03em;
}

.generation-form-section-description {
  margin: 0 0 1rem;
  font-size: 0.8rem;
  color: #57606a;
  line-height: 1.5;
}
```

---

## 10. Mobile-First Example

### Complete Mobile Form
```html
<div class="app-shell">
  <main>
    <button class="generation-submit-button secondary">
      ← Back
    </button>
    
    <div class="generation-page-header">
      <h1 class="generation-page-title">Create Images with AI</h1>
      <p class="generation-page-description">
        Transform your imagination into stunning visuals.
      </p>
    </div>
    
    <div class="generation-provider-selector">
      <label class="generation-provider-label">Select Provider</label>
      <div class="provider-cards">
        <!-- Provider cards -->
      </div>
    </div>
    
    <form class="generation-form-section">
      <div class="generation-prompt-container">
        <div class="generation-prompt-label">
          <span class="generation-prompt-label-text">Your Vision</span>
        </div>
        <div class="generation-prompt-input">
          <textarea placeholder="Describe what you want to see..." rows="6"></textarea>
          <div class="generation-prompt-counter">
            <span>0 / 32,000</span>
          </div>
        </div>
      </div>
      
      <div class="generation-controls">
        <!-- Single column on mobile -->
      </div>
      
      <div class="generation-actions">
        <button type="submit" class="generation-submit-button">
          ⬆ Generate
        </button>
      </div>
    </form>
  </main>
</div>
```

---

## Color Reference

### Status Colors
```
Info:    #0969da (text) on #ddf4ff (bg)
Success: #2ea043 (text) on #d3f9d8 (bg)
Warning: #bf8700 (text) on #fff8c5 (bg)
Error:   #d1242f (text) on #ffebe6 (bg)
```

### Interactive States
```
Default:  #d0d7de border, #fff bg
Hover:    #c9d1d9 border, #f6f8fa bg
Focus:    #1f6feb border, blue shadow
Disabled: 60% opacity
```

---

## Animation Keyframes

```css
@keyframes slideInDown {
  from {
    opacity: 0;
    transform: translateY(-1rem);
  }
  to {
    opacity: 1;
    transform: translateY(0);
  }
}

@keyframes pulse {
  0%, 100% {
    opacity: 0.3;
  }
  50% {
    opacity: 1;
  }
}
```

---

## Usage Tips

1. **Always use semantic HTML** - Use `<label>`, `<fieldset>`, proper heading hierarchy
2. **Maintain spacing consistency** - Use the spacing scale (8px, 16px, 24px, etc.)
3. **Test on mobile first** - Design mobile layouts, then enhance for larger screens
4. **Keep color contrast high** - Ensure WCAG AA compliance (4.5:1 for text)
5. **Provide clear feedback** - Show loading states, errors, and success messages
6. **Use descriptive placeholders** - Guide users with clear examples
7. **Make buttons discoverable** - Use clear, action-oriented button text
8. **Support keyboard navigation** - Tab order and keyboard shortcuts
9. **Show character limits** - Display current/max characters for text inputs
10. **Allow multiple input methods** - Support clicks, keyboard, and drag-drop

---

## Accessibility Checklist

- [ ] All form controls have associated labels
- [ ] Focus indicators are visible (outline or shadow)
- [ ] Color is not the only indicator of state
- [ ] Error messages are linked to fields
- [ ] Instructions are clear and concise
- [ ] Touch targets are at least 44×44px
- [ ] Keyboard shortcuts are documented
- [ ] Loading states announce progress
- [ ] Form validation is real-time where possible
- [ ] Tab order is logical and intuitive
