package com.example.framepost.admin;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;

import java.math.BigDecimal;
import java.util.List;

import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.example.framepost.billing.MarkupService;
import com.example.framepost.billing.MarkupService.MarkupSettingView;
import com.example.framepost.billing.MarkupService.MarkupSettingsView;
import com.example.framepost.cost.CostCatalogRegistry;

@RestController
@RequestMapping("/api/admin/markup")
public class AdminMarkupController {

    private final AdminAuthService auth;
    private final MarkupService markupService;

    public AdminMarkupController(AdminAuthService auth, MarkupService markupService) {
        this.auth = auth;
        this.markupService = markupService;
    }

    @GetMapping
    public MarkupSettingsView settings(HttpServletRequest request) {
        requireAdmin(request);
        return markupService.views();
    }

    @PutMapping("/default")
    public MarkupSettingsView updateDefault(
            @RequestBody UpdateRequest body,
            HttpServletRequest request
    ) {
        AdminUser admin = requireAdmin(request);
        markupService.save("default", body.percent(), admin.username());
        return markupService.views();
    }

    @PutMapping("/{key}")
    public MarkupSettingsView updateKey(
            @PathVariable String key,
            @RequestBody UpdateRequest body,
            HttpServletRequest request
    ) {
        AdminUser admin = requireAdmin(request);
        validateKey(key);
        markupService.save(key, body.percent(), admin.username());
        return markupService.views();
    }

    @DeleteMapping("/{key}")
    public MarkupSettingsView deleteKey(
            @PathVariable String key,
            HttpServletRequest request
    ) {
        AdminUser admin = requireAdmin(request);
        if ("default".equals(key)) {
            throw new IllegalArgumentException("Cannot delete default markup");
        }
        validateKey(key);
        markupService.save(key, null, admin.username());
        return markupService.views();
    }

    private void validateKey(String key) {
        if ("default".equals(key) || "chat".equals(key)) {
            return;
        }
        boolean found = CostCatalogRegistry.all().stream().anyMatch(c -> c.key().equals(key));
        if (!found) {
            throw new IllegalArgumentException("Unknown markup key: " + key);
        }
    }

    private AdminUser requireAdmin(HttpServletRequest request) {
        String token = null;
        if (request.getCookies() != null) {
            for (Cookie cookie : request.getCookies()) {
                if (AdminAuthService.COOKIE_NAME.equals(cookie.getName())) {
                    token = cookie.getValue();
                    break;
                }
            }
        }
        return auth.requireSession(token);
    }

    public record UpdateRequest(BigDecimal percent) {
    }
}
