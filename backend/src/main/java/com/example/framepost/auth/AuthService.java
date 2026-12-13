package com.example.framepost.auth;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import com.example.framepost.config.AuthProperties;
import com.example.framepost.storage.StorageService;

@Service
public class AuthService {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final long MAX_PROFILE_IMAGE_SIZE = 5 * 1024 * 1024;
    private static final List<String> PROFILE_IMAGE_TYPES = List.of(
            "image/jpeg", "image/png", "image/webp", "image/gif");

    private final UserRepository users;
    private final UserSessionRepository sessions;
    private final PasswordEncoder passwordEncoder;
    private final AuthProperties properties;
    private final StorageService storage;

    public AuthService(
            UserRepository users,
            UserSessionRepository sessions,
            PasswordEncoder passwordEncoder,
            AuthProperties properties,
            StorageService storage
    ) {
        this.users = users;
        this.sessions = sessions;
        this.passwordEncoder = passwordEncoder;
        this.properties = properties;
        this.storage = storage;
    }

    public User register(String username, String password) {
        String normalizedUsername = normalizeUsername(username);
        validatePassword(password);
        if (users.existsByUsername(normalizedUsername)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Username is already registered");
        }
        return users.save(new User(
                null,
                normalizedUsername,
                passwordEncoder.encode(password),
                Instant.now()
        ));
    }

    public User authenticate(String username, String password) {
        User user = users.findByUsername(normalizeUsername(username))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid username or password"));
        if (user.passwordHash() == null || !passwordEncoder.matches(password, user.passwordHash())) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid username or password");
        }
        return user;
    }

    public User authenticateGoogle(GoogleProfile profile) {
        return users.findByGoogleSubject(profile.subject())
                .map(existing -> updateGoogleProfile(existing, profile))
                .orElseGet(() -> users.save(new User(
                        null,
                        "google_" + shortHash(profile.subject()),
                        null,
                        Instant.now(),
                        profile.subject(),
                        profile.email(),
                        profile.name()
                )));
    }

    public User updateProfile(
            User user,
            String displayName,
            String email,
            MultipartFile profileImage,
            boolean removeProfileImage
    ) {
        String normalizedName = displayName == null ? "" : displayName.trim();
        if (normalizedName.isEmpty() || normalizedName.length() > 60) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Display name must be 1-60 characters");
        }
        String normalizedEmail = user.email();
        if (user.googleSubject() == null) {
            normalizedEmail = email == null || email.isBlank() ? null : email.trim();
            if (normalizedEmail != null
                    && (normalizedEmail.length() > 254 || !normalizedEmail.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+"))) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Email address is not valid");
            }
        }
        String newKey = storeProfileImage(user, profileImage);
        String imageKey = newKey != null ? newKey : removeProfileImage ? null : user.profileImageKey();
        User saved;
        try {
            saved = users.save(user.withProfile(normalizedName, normalizedEmail, imageKey));
        } catch (RuntimeException exception) {
            if (newKey != null) {
                storage.delete(newKey);
            }
            throw exception;
        }
        if (user.profileImageKey() != null && !user.profileImageKey().equals(imageKey)) {
            storage.delete(user.profileImageKey());
        }
        return saved;
    }

    public String profileImageUrl(User user) {
        return user.profileImageKey() == null ? null : storage.publicUrl(user.profileImageKey());
    }

    private String storeProfileImage(User user, MultipartFile profileImage) {
        if (profileImage == null || profileImage.isEmpty()) {
            return null;
        }
        String contentType = profileImage.getContentType();
        if (contentType == null || !PROFILE_IMAGE_TYPES.contains(contentType.toLowerCase(Locale.ROOT))) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Profile picture must be a JPEG, PNG, WebP or GIF image");
        }
        if (profileImage.getSize() > MAX_PROFILE_IMAGE_SIZE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Profile picture must be 5 MB or smaller");
        }
        String key = "user-avatars/" + user.id() + "/" + UUID.randomUUID();
        try (var input = profileImage.getInputStream()) {
            storage.store(key, input, profileImage.getSize(), contentType);
        } catch (IOException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unable to read profile picture", exception);
        }
        return key;
    }

    public String createSession(User user) {
        byte[] tokenBytes = new byte[32];
        RANDOM.nextBytes(tokenBytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(tokenBytes);
        Instant expiresAt = Instant.now().plus(properties.sessionHours(), ChronoUnit.HOURS);
        sessions.save(new UserSession(null, hash(token), user.id(), expiresAt));
        return token;
    }

    public User findBySession(String token) {
        if (token == null || token.isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication is required");
        }
        UserSession session = sessions.findByTokenHashAndExpiresAtAfter(hash(token), Instant.now())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication is required"));
        return users.findById(session.userId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication is required"));
    }

    public void deleteSession(String token) {
        if (token != null && !token.isBlank()) {
            sessions.deleteAll(sessions.findByTokenHashAndExpiresAtAfter(hash(token), Instant.now()).stream().toList());
        }
    }

    private String normalizeUsername(String username) {
        if (username == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Username is required");
        }
        String normalized = username.trim().toLowerCase();
        if (!normalized.matches("[a-z0-9_]{3,30}")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Username must be 3-30 letters, numbers, or underscores");
        }
        return normalized;
    }

    private void validatePassword(String password) {
        if (password == null || password.length() < 8 || password.length() > 128) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Password must be 8-128 characters");
        }
    }

    private String hash(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
        } catch (Exception exception) {
            throw new IllegalStateException("Unable to hash session token", exception);
        }
    }

    private User updateGoogleProfile(User user, GoogleProfile profile) {
        String displayName = user.displayName() != null && !user.displayName().isBlank()
                ? user.displayName()
                : profile.name();
        if (profile.email().equals(user.email()) && displayName.equals(user.displayName())) {
            return user;
        }
        return users.save(user.withProfile(displayName, profile.email(), user.profileImageKey()));
    }

    private String shortHash(String value) {
        return hash(value).substring(0, 22);
    }
}
