package com.example.framepost.homepage;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.example.framepost.auth.AuthService;

@RestController
@RequestMapping("/api/homepage")
public class HomepageController {

    private static final String USER_COOKIE_NAME = "framepost_session";

    private final AuthService authService;
    private final HomepageSettingsService settingsService;

    public HomepageController(AuthService authService, HomepageSettingsService settingsService) {
        this.authService = authService;
        this.settingsService = settingsService;
    }

    @GetMapping
    public HomepageSettingsService.HomepageSettingsView settings(HttpServletRequest request) {
        authService.findBySession(readSessionCookie(request));
        return settingsService.getSettings();
    }

    private String readSessionCookie(HttpServletRequest request) {
        if (request.getCookies() == null) {
            return null;
        }
        for (Cookie cookie : request.getCookies()) {
            if (USER_COOKIE_NAME.equals(cookie.getName())) {
                return cookie.getValue();
            }
        }
        return null;
    }
}
