package com.example.framepost.admin;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;

import org.springframework.boot.CommandLineRunner;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AdminAuthService implements CommandLineRunner {

    public static final String COOKIE_NAME = "framepost_admin_session";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final AdminUserRepository users;
    private final AdminSessionRepository sessions;
    private final PasswordEncoder passwordEncoder;
    private final AdminAuthProperties properties;

    public AdminAuthService(
            AdminUserRepository users,
            AdminSessionRepository sessions,
            PasswordEncoder passwordEncoder,
            AdminAuthProperties properties
    ) {
        this.users = users;
        this.sessions = sessions;
        this.passwordEncoder = passwordEncoder;
        this.properties = properties;
    }

    @Override
    public void run(String... args) {
        if (properties.bootstrapUsername() == null || properties.bootstrapUsername().isBlank()
                || properties.bootstrapPassword() == null || properties.bootstrapPassword().isBlank()
                || users.count() > 0) {
            return;
        }
        users.save(new AdminUser(
                null,
                normalizeUsername(properties.bootstrapUsername()),
                passwordEncoder.encode(properties.bootstrapPassword()),
                Instant.now()
        ));
    }

    public AdminUser authenticate(String username, String password) {
        AdminUser user = users.findByUsername(normalizeUsername(username))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid admin credentials"));
        if (!passwordEncoder.matches(password, user.passwordHash())) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid admin credentials");
        }
        return user;
    }

    public String createSession(AdminUser user) {
        byte[] tokenBytes = new byte[32];
        RANDOM.nextBytes(tokenBytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(tokenBytes);
        sessions.save(new AdminSession(
                null,
                hash(token),
                user.id(),
                Instant.now().plus(properties.sessionHours(), ChronoUnit.HOURS)
        ));
        return token;
    }

    public AdminUser findBySession(String token) {
        if (token == null || token.isBlank()) {
            throw required();
        }
        AdminSession session = sessions.findByTokenHashAndExpiresAtAfter(hash(token), Instant.now())
                .orElseThrow(this::required);
        return users.findById(session.adminUserId()).orElseThrow(this::required);
    }

    public AdminUser requireSession(String token) {
        return findBySession(token);
    }

    public void deleteSession(String token) {
        if (token != null && !token.isBlank()) {
            sessions.deleteAll(sessions.findAllByTokenHashAndExpiresAtAfter(hash(token), Instant.now()));
        }
    }

    public AdminAuthProperties properties() {
        return properties;
    }

    private String normalizeUsername(String username) {
        if (username == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Username is required");
        }
        String normalized = username.trim().toLowerCase();
        if (!normalized.matches("[a-z0-9_]{3,30}")) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Username must be 3-30 letters, numbers, or underscores"
            );
        }
        return normalized;
    }

    private ResponseStatusException required() {
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Admin authentication is required");
    }

    private String hash(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
        } catch (Exception exception) {
            throw new IllegalStateException("Unable to hash admin session token", exception);
        }
    }
}
