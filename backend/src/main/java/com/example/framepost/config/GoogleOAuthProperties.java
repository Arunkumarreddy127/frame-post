package com.example.framepost.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "framepost.google")
public record GoogleOAuthProperties(
        String clientId,
        String clientSecret,
        String redirectUri,
        String frontendUrl
) {
    public boolean isConfigured() {
        return present(clientId) && present(clientSecret) && present(redirectUri) && present(frontendUrl);
    }

    private boolean present(String value) {
        return value != null && !value.isBlank();
    }
}
