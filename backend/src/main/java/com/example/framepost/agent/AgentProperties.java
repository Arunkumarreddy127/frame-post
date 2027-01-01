package com.example.framepost.agent;

import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Enablement policy and environment defaults. An empty {@code allowedUsers} allows every user who is not
 * excluded; entries are usernames or user ids.
 */
@ConfigurationProperties("framepost.agent")
public record AgentProperties(
        @DefaultValue("false") boolean enabled,
        List<String> allowedUsers,
        List<String> excludedUsers,
        @DefaultValue Limits limits
) {

    public record Limits(
            @DefaultValue("30") int modelSteps,
            @DefaultValue("10") int activeMinutes,
            Long tokens,
            @DefaultValue("10") int paidCalls,
            @DefaultValue("2") int retries,
            @DefaultValue("2") int activeRunsPerUser
    ) {
    }

    public boolean enabledFor(String userId, String username) {
        if (!enabled || contains(excludedUsers, userId, username)) {
            return false;
        }
        return allowedUsers == null || allowedUsers.stream().allMatch(String::isBlank)
                || contains(allowedUsers, userId, username);
    }

    private static boolean contains(List<String> entries, String userId, String username) {
        return entries != null && entries.stream().map(String::trim)
                .anyMatch(entry -> entry.equals(userId) || entry.equalsIgnoreCase(username));
    }
}
