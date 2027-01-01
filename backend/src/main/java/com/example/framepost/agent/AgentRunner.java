package com.example.framepost.agent;

import java.time.Duration;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import jakarta.annotation.PreDestroy;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.example.framepost.generation.GenerationEvents;

/** Takes queued runs under a lease and executes them in the background, independent of any browser. */
@Component
@Profile("!migrate-content-generations & !migrate-video-generations & !migrate-storage-keys & !migrate-content-media")
public class AgentRunner {

    private static final Duration LEASE = Duration.ofSeconds(60);
    private static final int MAX_CONCURRENT = 20;
    private static final Logger log = LoggerFactory.getLogger(AgentRunner.class);

    private final AgentStore store;
    private final AgentEngine engine;
    private final AgentActionService actions;
    private final AgentRunService runs;
    private final AgentProperties properties;
    private final String owner = UUID.randomUUID().toString();
    private final Set<String> inFlight = ConcurrentHashMap.newKeySet();
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    public AgentRunner(AgentStore store, AgentEngine engine, AgentActionService actions, AgentRunService runs,
            AgentProperties properties, GenerationEvents generationEvents) {
        this.store = store;
        this.engine = engine;
        this.actions = actions;
        this.runs = runs;
        this.properties = properties;
        generationEvents.onPublish(id -> {
            if (!executor.isShutdown()) {
                executor.submit(() -> guard("generation " + id, () -> actions.onGeneration(id)));
            }
        });
    }

    @Scheduled(fixedDelay = 1_000, initialDelay = 2_000)
    public void poll() {
        if (!properties.enabled() || executor.isShutdown()) {
            return;
        }
        while (inFlight.size() < MAX_CONCURRENT) {
            AgentRun run = store.claim(owner, LEASE).orElse(null);
            if (run == null) {
                return;
            }
            inFlight.add(run.id);
            executor.submit(() -> {
                try {
                    engine.run(run);
                } finally {
                    inFlight.remove(run.id);
                }
            });
        }
    }

    @Scheduled(fixedDelay = 10_000, initialDelay = 5_000)
    public void heartbeat() {
        if (!inFlight.isEmpty()) {
            store.heartbeat(owner, Set.copyOf(inFlight), LEASE);
        }
        long recovered = store.releaseExpired();
        if (recovered > 0) {
            log.warn("Recovered {} agent runs whose worker stopped", recovered);
        }
    }

    @Scheduled(fixedDelay = 30_000, initialDelay = 15_000)
    public void sweep() {
        guard("action sweep", actions::sweep);
        guard("run expiry", runs::expireStale);
    }

    @PreDestroy
    void shutdown() {
        executor.shutdownNow();
        try {
            store.releaseOwnedBy(owner);
        } catch (RuntimeException exception) {
            log.warn("Could not release agent runs; they are recovered when their lease ends", exception);
        }
    }

    private void guard(String what, Runnable task) {
        try {
            task.run();
        } catch (RuntimeException exception) {
            log.warn("Agent {} failed", what, exception);
        }
    }
}
