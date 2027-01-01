package com.example.framepost.agent;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/** Run limits: the admin setting, otherwise the environment default. Read from MongoDB every time. */
@Service
public class AgentLimitsService {

    public enum Limit {
        MODEL_STEPS("modelSteps", "Model steps per run", 1, 100, p -> (long) p.modelSteps()),
        ACTIVE_MINUTES("activeMinutes", "Active minutes per run", 1, 60, p -> (long) p.activeMinutes()),
        TOKENS("tokens", "Tokens per run", 10_000, 5_000_000, AgentProperties.Limits::tokens),
        PAID_CALLS("paidCalls", "Paid calls per run", 0, 50, p -> (long) p.paidCalls()),
        RETRIES("retries", "Retries for temporary provider errors", 0, 5, p -> (long) p.retries()),
        ACTIVE_RUNS_PER_USER("activeRunsPerUser", "Active runs per user", 1, 10,
                p -> (long) p.activeRunsPerUser());

        final String key;
        final String label;
        final long min;
        final long max;
        final Function<AgentProperties.Limits, Long> fallback;

        Limit(String key, String label, long min, long max, Function<AgentProperties.Limits, Long> fallback) {
            this.key = key;
            this.label = label;
            this.min = min;
            this.max = max;
            this.fallback = fallback;
        }
    }

    public record LimitView(String key, String label, Long value, Long defaultValue, long min, long max,
            boolean custom, String updatedBy, Instant updatedAt) {
    }

    private final MongoTemplate mongo;
    private final AgentProperties properties;

    public AgentLimitsService(MongoTemplate mongo, AgentProperties properties) {
        this.mongo = mongo;
        this.properties = properties;
    }

    public List<LimitView> views() {
        Map<String, AgentSetting> settings = settings();
        return Arrays.stream(Limit.values()).map(limit -> {
            AgentSetting setting = settings.get(limit.key);
            Long fallback = limit.fallback.apply(properties.limits());
            return new LimitView(limit.key, limit.label, setting == null ? fallback : Long.valueOf(setting.value()),
                    fallback, limit.min, limit.max, setting != null,
                    setting == null ? null : setting.updatedBy(), setting == null ? null : setting.updatedAt());
        }).toList();
    }

    public AgentLimits forNewRun() {
        Map<String, AgentSetting> settings = settings();
        Long tokens = value(settings, Limit.TOKENS);
        return new AgentLimits(
                value(settings, Limit.MODEL_STEPS).intValue(),
                value(settings, Limit.ACTIVE_MINUTES).intValue(),
                tokens,
                value(settings, Limit.PAID_CALLS).intValue(),
                value(settings, Limit.RETRIES).intValue());
    }

    public int activeRunsPerUser() {
        return value(settings(), Limit.ACTIVE_RUNS_PER_USER).intValue();
    }

    /** A null value removes the admin setting. Nothing is saved unless every value is valid. */
    public List<LimitView> update(Map<String, Long> values, String adminUsername) {
        Map<String, Limit> limits = Arrays.stream(Limit.values())
                .collect(Collectors.toMap(limit -> limit.key, Function.identity()));
        values.forEach((key, value) -> {
            Limit limit = limits.get(key);
            if (limit == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown limit: " + key);
            }
            if (value != null && (value < limit.min || value > limit.max)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        limit.label + " must be between " + limit.min + " and " + limit.max);
            }
        });
        values.forEach((key, value) -> {
            if (value == null) {
                AgentSetting existing = mongo.findById(key, AgentSetting.class);
                if (existing != null) {
                    mongo.remove(existing);
                }
            } else {
                mongo.save(new AgentSetting(key, value, adminUsername, Instant.now()));
            }
        });
        return views();
    }

    private Long value(Map<String, AgentSetting> settings, Limit limit) {
        AgentSetting setting = settings.get(limit.key);
        return setting == null ? limit.fallback.apply(properties.limits()) : Long.valueOf(setting.value());
    }

    private Map<String, AgentSetting> settings() {
        return mongo.findAll(AgentSetting.class).stream()
                .collect(Collectors.toMap(AgentSetting::key, Function.identity()));
    }
}
