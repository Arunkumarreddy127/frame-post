package com.example.framepost.billing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@ActiveProfiles("test")
class MarkupServiceTest {

    @Autowired
    private MarkupService markupService;

    @Autowired
    private MarkupSettingRepository repository;

    @Test
    void envDefaultIsReturnedWhenNoDatabaseEntry() {
        repository.deleteAll();
        var percent = markupService.percentFor("unknown-key");
        assertEquals(new BigDecimal("200"), percent);
    }

    @Test
    void overrideBeatsDefault() {
        repository.deleteAll();
        markupService.save("gpt-image", new BigDecimal("150"), "admin");
        var percent = markupService.percentFor("gpt-image");
        assertEquals(new BigDecimal("150"), percent);
    }

    @Test
    void deletingOverrideFallsBackToDefault() {
        repository.deleteAll();
        markupService.save("gpt-image", new BigDecimal("150"), "admin");
        markupService.save("gpt-image", null, "admin");
        var percent = markupService.percentFor("gpt-image");
        assertEquals(new BigDecimal("200"), percent);
    }

    @Test
    void viewsListsAllOverrides() {
        repository.deleteAll();
        markupService.save("gpt-image", new BigDecimal("100"), "admin");
        markupService.save("chat", new BigDecimal("50"), "admin");
        
        var views = markupService.views();
        assertEquals(2, views.overrides().size());
        assertTrue(views.overrides().stream().anyMatch(v -> "gpt-image".equals(v.key())));
        assertTrue(views.overrides().stream().anyMatch(v -> "chat".equals(v.key())));
    }

    @Test
    void validationRejectsNegativeMarkup() {
        assertThrows(IllegalArgumentException.class, 
            () -> markupService.save("test", new BigDecimal("-1"), "admin"));
    }

    @Test
    void validationRejectsMarkupOver1000() {
        assertThrows(IllegalArgumentException.class, 
            () -> markupService.save("test", new BigDecimal("1001"), "admin"));
    }

    @Test
    void validationRejectsMoreThan2DecimalPlaces() {
        assertThrows(IllegalArgumentException.class, 
            () -> markupService.save("test", new BigDecimal("100.123"), "admin"));
    }

    @Test
    void cacheIsInvalidatedAfterSave() {
        repository.deleteAll();
        markupService.save("gpt-image", new BigDecimal("100"), "admin");
        assertEquals(new BigDecimal("100"), markupService.percentFor("gpt-image"));
        
        markupService.save("gpt-image", new BigDecimal("150"), "admin");
        assertEquals(new BigDecimal("150"), markupService.percentFor("gpt-image"));
    }
}
