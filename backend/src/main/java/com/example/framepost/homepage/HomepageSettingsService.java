package com.example.framepost.homepage;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class HomepageSettingsService {

    private static final String SETTINGS_ID = "global";
    private static final int MAX_TITLE_LENGTH = 80;
    private static final List<HomepageSection> DEFAULT_SECTIONS = List.of(
            new HomepageSection("greeting", true, "Hello, {username}"),
            new HomepageSection("checklist", true, "Getting started"),
            new HomepageSection("quickPrompt", true, ""),
            new HomepageSection("createTypes", true, "Create"),
            new HomepageSection("continue", true, "Continue"),
            new HomepageSection("recentCreations", true, "Recent creations"),
            new HomepageSection("shortcuts", true, "Shortcuts")
    );
    private static final Map<String, HomepageSection> DEFAULTS_BY_KEY = defaultsByKey();

    private final HomepageSettingsRepository repository;

    public HomepageSettingsService(HomepageSettingsRepository repository) {
        this.repository = repository;
    }

    public HomepageSettingsView getSettings() {
        return repository.findById(SETTINGS_ID)
                .map(this::mergeWithDefaults)
                .orElseGet(() -> new HomepageSettingsView(DEFAULT_SECTIONS, null, null));
    }

    public HomepageSettingsView save(List<HomepageSection> sections, String updatedBy) {
        validate(sections);
        List<HomepageSection> normalized = sections.stream()
                .map(section -> {
                    HomepageSection defaults = DEFAULTS_BY_KEY.get(section.key());
                    String title = section.title() == null || section.title().isBlank()
                            ? defaults.title()
                            : section.title().trim();
                    return new HomepageSection(section.key(), section.enabled(), title);
                })
                .toList();
        HomepageSettingsDocument saved = repository.save(new HomepageSettingsDocument(
                SETTINGS_ID,
                normalized,
                updatedBy,
                Instant.now()
        ));
        return new HomepageSettingsView(saved.sections(), saved.updatedBy(), saved.updatedAt());
    }

    private HomepageSettingsView mergeWithDefaults(HomepageSettingsDocument document) {
        Map<String, HomepageSection> storedByKey = new LinkedHashMap<>();
        if (document.sections() != null) {
            for (HomepageSection section : document.sections()) {
                if (section != null && DEFAULTS_BY_KEY.containsKey(section.key())) {
                    storedByKey.putIfAbsent(section.key(), section);
                }
            }
        }

        List<HomepageSection> merged = new ArrayList<>();
        for (HomepageSection stored : storedByKey.values()) {
            HomepageSection defaults = DEFAULTS_BY_KEY.get(stored.key());
            merged.add(new HomepageSection(
                    stored.key(),
                    stored.enabled() == null ? defaults.enabled() : stored.enabled(),
                    stored.title() == null || stored.title().isBlank() ? defaults.title() : stored.title()
            ));
        }
        for (HomepageSection defaults : DEFAULT_SECTIONS) {
            if (!storedByKey.containsKey(defaults.key())) {
                merged.add(defaults);
            }
        }
        return new HomepageSettingsView(merged, document.updatedBy(), document.updatedAt());
    }

    private void validate(List<HomepageSection> sections) {
        if (sections == null || sections.size() != DEFAULT_SECTIONS.size()) {
            throw invalid("Exactly one entry for every homepage section is required");
        }
        Set<String> keys = new LinkedHashSet<>();
        for (HomepageSection section : sections) {
            if (section == null || section.key() == null || !DEFAULTS_BY_KEY.containsKey(section.key())) {
                throw invalid("Unknown homepage section");
            }
            if (!keys.add(section.key())) {
                throw invalid("Duplicate homepage section: " + section.key());
            }
            if (section.enabled() == null) {
                throw invalid("Enabled is required for section: " + section.key());
            }
            if (section.title() != null && section.title().length() > MAX_TITLE_LENGTH) {
                throw invalid("Titles cannot exceed " + MAX_TITLE_LENGTH + " characters");
            }
        }
        if (keys.size() != DEFAULT_SECTIONS.size()) {
            throw invalid("Exactly one entry for every homepage section is required");
        }
    }

    private ResponseStatusException invalid(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    private static Map<String, HomepageSection> defaultsByKey() {
        Map<String, HomepageSection> defaults = new LinkedHashMap<>();
        for (HomepageSection section : DEFAULT_SECTIONS) {
            defaults.put(section.key(), section);
        }
        return Map.copyOf(defaults);
    }

    public record HomepageSettingsView(
            List<HomepageSection> sections,
            String updatedBy,
            Instant updatedAt
    ) {
    }
}
