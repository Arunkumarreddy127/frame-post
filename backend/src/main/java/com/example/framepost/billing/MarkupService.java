package com.example.framepost.billing;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Service;

/**
 * Manages per-key markup percentage overrides and application-level fallback. Resolution order:
 * per-key override → application-level value (DB) → env default.
 */
@Service
public class MarkupService {

    private static final String DEFAULT_KEY = "default";
    private static final int MAX_PERCENT = 1000;
    private static final int DECIMAL_PLACES = 2;

    private final MarkupSettingRepository repository;
    private final BillingProperties properties;
    private final Map<String, BigDecimal> cache = new ConcurrentHashMap<>();

    public MarkupService(MarkupSettingRepository repository, BillingProperties properties) {
        this.repository = repository;
        this.properties = properties;
    }

    /**
     * Returns the effective markup percent for a key. Resolution:
     * per-key override → application-level (DB) → env default.
     */
    public BigDecimal percentFor(String key) {
        return cache.computeIfAbsent(key, k -> {
            var override = repository.findById(k);
            if (override.isPresent()) {
                return override.get().percent();
            }
            var defaultSetting = repository.findById(DEFAULT_KEY);
            if (defaultSetting.isPresent()) {
                return defaultSetting.get().percent();
            }
            return properties.defaultMarkupPercent();
        });
    }

    /**
     * Saves a per-key override or updates the application-level default. Pass {@code null} or blank
     * to delete a per-key override and fall back to the default. The "default" key cannot be deleted.
     */
    public void save(String key, BigDecimal percent, String adminUsername) {
        if (percent != null) {
            validate(percent);
            repository.save(new MarkupSetting(key, percent, adminUsername, Instant.now()));
        } else {
            if (!DEFAULT_KEY.equals(key)) {
                repository.deleteById(key);
            }
        }
        cache.remove(key);
    }

    /**
     * Returns all per-key overrides and effective values. The "default" entry is always included.
     */
    public MarkupSettingsView views() {
        List<MarkupSettingView> overrides = new ArrayList<>();
        for (var setting : repository.findAll()) {
            overrides.add(new MarkupSettingView(
                    setting.id(),
                    setting.percent(),
                    "OVERRIDE"
            ));
        }

        BigDecimal effectiveDefault = properties.defaultMarkupPercent();
        var defaultSetting = repository.findById(DEFAULT_KEY);
        if (defaultSetting.isPresent()) {
            effectiveDefault = defaultSetting.get().percent();
        }

        return new MarkupSettingsView(effectiveDefault, overrides);
    }

    private void validate(BigDecimal percent) {
        if (percent == null) {
            return;
        }
        if (percent.signum() < 0) {
            throw new IllegalArgumentException("Markup percent cannot be negative");
        }
        if (percent.compareTo(BigDecimal.valueOf(MAX_PERCENT)) > 0) {
            throw new IllegalArgumentException("Markup percent cannot exceed " + MAX_PERCENT);
        }
        if (percent.scale() > DECIMAL_PLACES) {
            throw new IllegalArgumentException("Markup percent can have at most " + DECIMAL_PLACES + " decimal places");
        }
    }

    public record MarkupSettingsView(
            BigDecimal effectiveDefault,
            List<MarkupSettingView> overrides
    ) {
    }

    public record MarkupSettingView(
            String key,
            BigDecimal percent,
            String source
    ) {
    }
}
