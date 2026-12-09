package com.example.framepost.admin;

import java.time.Instant;
import java.util.List;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/admin/configurations")
public class AdminConfigurationController {

    private static final String COOKIE_NAME = "framepost_admin_session";

    private final AdminAuthService authService;
    private final RuntimeConfigurationRepository configurations;

    public AdminConfigurationController(
            AdminAuthService authService,
            RuntimeConfigurationRepository configurations
    ) {
        this.authService = authService;
        this.configurations = configurations;
    }

    @GetMapping
    public List<ConfigurationResponse> list(HttpServletRequest request) {
        AdminUser admin = currentAdmin(request);
        return configurations.findAll().stream()
                .sorted((left, right) -> left.key().compareToIgnoreCase(right.key()))
                .map(configuration -> ConfigurationResponse.from(configuration))
                .toList();
    }

    @PutMapping("/{key}")
    public ConfigurationResponse upsert(
            @PathVariable String key,
            @RequestBody ConfigurationRequest input,
            HttpServletRequest request
    ) {
        AdminUser admin = currentAdmin(request);
        String normalizedKey = normalizeKey(key);
        RuntimeConfiguration existing = configurations.findByKey(normalizedKey).orElse(null);
        RuntimeConfiguration saved = configurations.save(new RuntimeConfiguration(
                existing == null ? null : existing.id(),
                normalizedKey,
                input.value() == null ? "" : input.value(),
                Instant.now(),
                admin.username()
        ));
        return ConfigurationResponse.from(saved);
    }

    @DeleteMapping("/{key}")
    public void delete(@PathVariable String key, HttpServletRequest request) {
        currentAdmin(request);
        configurations.findByKey(normalizeKey(key)).ifPresent(configurations::delete);
    }

    private AdminUser currentAdmin(HttpServletRequest request) {
        String token = null;
        if (request.getCookies() != null) {
            for (Cookie cookie : request.getCookies()) {
                if (COOKIE_NAME.equals(cookie.getName())) {
                    token = cookie.getValue();
                    break;
                }
            }
        }
        return authService.findBySession(token);
    }

    private String normalizeKey(String key) {
        String normalized = key == null ? "" : key.trim();
        if (!normalized.matches("[A-Za-z0-9][A-Za-z0-9._-]{0,99}")) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Configuration keys must be 1-100 characters using letters, numbers, '.', '_' or '-'."
            );
        }
        return normalized;
    }

    public record ConfigurationRequest(String value) {
    }

    public record ConfigurationResponse(
            String key,
            String value,
            Instant updatedAt,
            String updatedBy
    ) {
        static ConfigurationResponse from(RuntimeConfiguration configuration) {
            return new ConfigurationResponse(
                    configuration.key(),
                    configuration.value(),
                    configuration.updatedAt(),
                    configuration.updatedBy()
            );
        }
    }
}
