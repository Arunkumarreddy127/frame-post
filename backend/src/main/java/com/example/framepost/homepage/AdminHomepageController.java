package com.example.framepost.homepage;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.example.framepost.admin.AdminAuthService;
import com.example.framepost.admin.AdminUser;

@RestController
@RequestMapping("/api/admin/homepage")
public class AdminHomepageController {

    private final AdminAuthService authService;
    private final HomepageSettingsService settingsService;

    public AdminHomepageController(
            AdminAuthService authService,
            HomepageSettingsService settingsService
    ) {
        this.authService = authService;
        this.settingsService = settingsService;
    }

    @GetMapping
    public HomepageSettingsService.HomepageSettingsView settings(HttpServletRequest request) {
        requireAdmin(request);
        return settingsService.getSettings();
    }

    @PutMapping
    public HomepageSettingsService.HomepageSettingsView update(
            @RequestBody UpdateRequest body,
            HttpServletRequest request
    ) {
        AdminUser admin = requireAdmin(request);
        return settingsService.save(body == null ? null : body.sections(), admin.username());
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
        return authService.requireSession(token);
    }

    public record UpdateRequest(java.util.List<HomepageSection> sections) {
    }
}
