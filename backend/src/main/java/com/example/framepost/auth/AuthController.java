package com.example.framepost.auth;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.example.framepost.config.AuthProperties;
import com.example.framepost.config.GoogleOAuthProperties;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private static final String COOKIE_NAME = "framepost_session";

    private final AuthService authService;
    private final AuthProperties properties;
    private final GoogleOAuthService googleOAuthService;
    private final GoogleOAuthProperties googleProperties;

    public AuthController(
            AuthService authService,
            AuthProperties properties,
            GoogleOAuthService googleOAuthService,
            GoogleOAuthProperties googleProperties
    ) {
        this.authService = authService;
        this.properties = properties;
        this.googleOAuthService = googleOAuthService;
        this.googleProperties = googleProperties;
    }

    @PostMapping("/register")
    public UserResponse register(@RequestBody Credentials credentials, HttpServletResponse response) {
        User user = authService.register(credentials.username(), credentials.password());
        writeSessionCookie(response, authService.createSession(user));
        return userResponse(user);
    }

    @PostMapping("/login")
    public UserResponse login(@RequestBody Credentials credentials, HttpServletResponse response) {
        User user = authService.authenticate(credentials.username(), credentials.password());
        writeSessionCookie(response, authService.createSession(user));
        return userResponse(user);
    }

    @GetMapping("/me")
    public UserResponse me(HttpServletRequest request) {
        return userResponse(authService.findBySession(readSessionCookie(request)));
    }

    @PutMapping(path = "/me", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public UserResponse updateMe(
            HttpServletRequest request,
            @RequestParam String displayName,
            @RequestParam(required = false) String email,
            @RequestPart(name = "profileImage", required = false) MultipartFile profileImage,
            @RequestParam(defaultValue = "false") boolean removeProfileImage
    ) {
        User user = authService.findBySession(readSessionCookie(request));
        return userResponse(authService.updateProfile(user, displayName, email, profileImage, removeProfileImage));
    }

    private UserResponse userResponse(User user) {
        return UserResponse.from(user, authService.profileImageUrl(user));
    }

    @GetMapping("/google")
    public void googleLogin(
            HttpServletRequest request,
            HttpServletResponse response,
            @RequestParam(required = false) String returnTo
    ) throws java.io.IOException {
        if (!googleProperties.isConfigured()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Google login is not configured");
        }
        String state = googleOAuthService.createState(request.getSession(true), safeReturnTo(returnTo));
        response.sendRedirect(googleOAuthService.authorizationUrl(state));
    }

    @GetMapping("/google/callback")
    public void googleCallback(
            HttpServletRequest request,
            HttpServletResponse response,
            @RequestParam String code,
            @RequestParam String state
    ) throws java.io.IOException {
        String returnTo = googleOAuthService.consumeState(request.getSession(false), state);
        try {
            User user = authService.authenticateGoogle(googleOAuthService.fetchProfile(code));
            writeSessionCookie(response, authService.createSession(user));
            response.sendRedirect(googleProperties.frontendUrl() + returnTo);
        } catch (ResponseStatusException exception) {
            response.sendRedirect(googleProperties.frontendUrl() + "/login?google=failed");
        }
    }

    @PostMapping("/logout")
    public void logout(HttpServletRequest request, HttpServletResponse response) {
        authService.deleteSession(readSessionCookie(request));
        Cookie cookie = new Cookie(COOKIE_NAME, "");
        cookie.setHttpOnly(true);
        cookie.setSecure(properties.cookieSecure());
        cookie.setPath("/");
        cookie.setMaxAge(0);
        response.addCookie(cookie);
    }

    private void writeSessionCookie(HttpServletResponse response, String token) {
        Cookie cookie = new Cookie(COOKIE_NAME, token);
        cookie.setHttpOnly(true);
        cookie.setSecure(properties.cookieSecure());
        cookie.setPath("/");
        cookie.setMaxAge((int) (properties.sessionHours() * 60 * 60));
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

    public record UserResponse(
            String username,
            String email,
            String authProvider,
            String profileImageUrl,
            String loginName
    ) {
        static UserResponse from(User user, String profileImageUrl) {
            String visibleName = user.displayName() != null && !user.displayName().isBlank()
                    ? user.displayName()
                    : user.username();
            return new UserResponse(
                    visibleName,
                    user.email(),
                    user.googleSubject() == null ? "password" : "google",
                    profileImageUrl,
                    user.googleSubject() == null ? user.username() : null
            );
        }
    }

    private String safeReturnTo(String returnTo) {
        if (returnTo == null || returnTo.isBlank() || !returnTo.startsWith("/") || returnTo.startsWith("//")) {
            return "/home";
        }
        return returnTo;
    }
}
