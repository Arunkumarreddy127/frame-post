package com.example.framepost.homepage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class HomepageSettingsServiceTest {

    @Mock
    private HomepageSettingsRepository repository;

    @InjectMocks
    private HomepageSettingsService service;

    @Test
    void returnsDefaultsWhenNoSettingsAreStored() {
        when(repository.findById("global")).thenReturn(Optional.empty());

        HomepageSettingsService.HomepageSettingsView settings = service.getSettings();

        assertEquals(
                List.of("greeting", "checklist", "quickPrompt", "createTypes", "continue", "recentCreations", "shortcuts"),
                settings.sections().stream().map(HomepageSection::key).toList()
        );
        assertTrue(settings.sections().stream().allMatch(HomepageSection::enabled));
        assertEquals("Hello, {username}", settings.sections().getFirst().title());
    }

    @Test
    void mergesStoredOrderWithNewDefaultsAndIgnoresUnknownKeys() {
        Instant updatedAt = Instant.parse("2026-01-01T00:00:00Z");
        when(repository.findById("global")).thenReturn(Optional.of(new HomepageSettingsDocument(
                "global",
                List.of(
                        new HomepageSection("continue", false, "Keep going"),
                        new HomepageSection("removedSection", true, "Ignore me"),
                        new HomepageSection("greeting", true, "Hi, {username}")
                ),
                "admin",
                updatedAt
        )));

        HomepageSettingsService.HomepageSettingsView settings = service.getSettings();

        assertEquals("continue", settings.sections().getFirst().key());
        assertEquals("Keep going", settings.sections().getFirst().title());
        assertEquals("greeting", settings.sections().get(1).key());
        assertEquals("checklist", settings.sections().get(2).key());
        assertEquals("admin", settings.updatedBy());
        assertEquals(updatedAt, settings.updatedAt());
    }

    @Test
    void replacesAllSectionsAndUsesDefaultTitleWhenTitleIsBlank() {
        when(repository.save(any(HomepageSettingsDocument.class))).thenAnswer(invocation -> invocation.getArgument(0));
        List<HomepageSection> sections = defaults();
        sections.set(2, new HomepageSection("quickPrompt", false, "  "));

        HomepageSettingsService.HomepageSettingsView saved = service.save(sections, "admin");

        assertEquals("", saved.sections().get(2).title());
        assertEquals("admin", saved.updatedBy());
        verify(repository).save(any(HomepageSettingsDocument.class));
    }

    @Test
    void rejectsUnknownDuplicateMissingAndOverlongSections() {
        List<HomepageSection> sections = defaults();

        List<HomepageSection> unknown = new ArrayList<>(sections);
        unknown.set(0, new HomepageSection("unknown", true, "title"));
        assertThrows(ResponseStatusException.class, () -> service.save(unknown, "admin"));

        List<HomepageSection> duplicate = new ArrayList<>(sections);
        duplicate.set(1, duplicate.getFirst());
        assertThrows(ResponseStatusException.class, () -> service.save(duplicate, "admin"));

        assertThrows(ResponseStatusException.class, () -> service.save(sections.subList(1, sections.size()), "admin"));

        List<HomepageSection> longTitle = new ArrayList<>(sections);
        longTitle.set(0, new HomepageSection("greeting", true, "x".repeat(81)));
        assertThrows(ResponseStatusException.class, () -> service.save(longTitle, "admin"));
    }

    private List<HomepageSection> defaults() {
        when(repository.findById("global")).thenReturn(Optional.empty());
        return new ArrayList<>(service.getSettings().sections());
    }
}
