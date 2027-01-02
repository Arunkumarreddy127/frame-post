package com.example.framepost.format;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import com.example.framepost.auth.AuthService;
import com.example.framepost.auth.User;

/** The signed-in user of a creative direction request. */
@Component
public class SessionUsers {

    private static final String COOKIE_NAME = "framepost_session";

    private final AuthService authService;

    public SessionUsers(AuthService authService) {
        this.authService = authService;
    }

    public User require(HttpServletRequest request) {
        if (request.getCookies() != null) {
            for (Cookie cookie : request.getCookies()) {
                if (COOKIE_NAME.equals(cookie.getName())) {
                    return authService.findBySession(cookie.getValue());
                }
            }
        }
        throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication is required");
    }
}
