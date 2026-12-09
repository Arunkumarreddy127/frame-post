package com.example.framepost.admin;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/auth")
public class AdminAuthController {

    private static final String COOKIE_NAME = "framepost_admin_session";

    private final AdminAuthService authService;

    public AdminAuthController(AdminAuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/login")
    public AdminResponse login(
            @RequestBody Credentials credentials,
            HttpServletResponse response
    ) {
        AdminUser user = authService.authenticate(credentials.username(), credentials.password());
        writeSessionCookie(response, authService.createSession(user));
        return AdminResponse.from(user);
    }

    @GetMapping("/me")
    public AdminResponse me(HttpServletRequest request) {
        return AdminResponse.from(authService.findBySession(readSessionCookie(request)));
    }

    @PostMapping("/logout")
    public void logout(HttpServletRequest request, HttpServletResponse response) {
        authService.deleteSession(readSessionCookie(request));
        Cookie cookie = new Cookie(COOKIE_NAME, "");
        cookie.setHttpOnly(true);
        cookie.setSecure(authService.properties().cookieSecure());
        cookie.setPath("/");
        cookie.setMaxAge(0);
        response.addCookie(cookie);
    }

    private void writeSessionCookie(HttpServletResponse response, String token) {
        Cookie cookie = new Cookie(COOKIE_NAME, token);
        cookie.setHttpOnly(true);
        cookie.setSecure(authService.properties().cookieSecure());
        cookie.setPath("/");
        cookie.setMaxAge((int) (authService.properties().sessionHours() * 60 * 60));
        response.addCookie(cookie);
    }

    private String readSessionCookie(HttpServletRequest request) {
        if (request.getCookies() == null) {
            return null;
        }
        for (Cookie cookie : request.getCookies()) {
            if (COOKIE_NAME.equals(cookie.getName())) {
                return cookie.getValue();
            }
        }
        return null;
    }

    public record Credentials(String username, String password) {
    }

    public record AdminResponse(String username) {
        static AdminResponse from(AdminUser user) {
            return new AdminResponse(user.username());
        }
    }
}
