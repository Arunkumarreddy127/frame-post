package com.example.framepost.admin;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "framepost.admin")
public record AdminAuthProperties(
        boolean cookieSecure,
        long sessionHours,
        String bootstrapUsername,
        String bootstrapPassword
) {
}
