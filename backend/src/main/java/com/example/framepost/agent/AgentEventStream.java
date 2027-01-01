package com.example.framepost.agent;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * Saves run events and serves them over SSE. Each stream reads from MongoDB, so replay and live delivery
 * are one path and it works whichever instance is executing the run.
 */
@Component
public class AgentEventStream {

    private static final Duration STREAM_TIMEOUT = Duration.ofMinutes(30);
    private static final long POLL_MILLIS = 500;
    private static final Duration GAP_PATIENCE = Duration.ofSeconds(2);
    private static final Duration PING_INTERVAL = Duration.ofSeconds(15);

    private final AgentStore store;
    private final Object signal = new Object();

    public AgentEventStream(AgentStore store) {
        this.store = store;
    }

    public void publish(String runId, String type, Map<String, Object> data) {
        store.appendEvent(runId, type, data);
        synchronized (signal) {
            signal.notifyAll();
        }
    }

    public SseEmitter subscribe(String runId, long afterSequence) {
        SseEmitter emitter = new SseEmitter(STREAM_TIMEOUT.toMillis());
        Thread reader = Thread.ofVirtual().name("agent-stream-" + runId)
                .unstarted(() -> stream(emitter, runId, afterSequence));
        emitter.onCompletion(reader::interrupt);
        emitter.onTimeout(reader::interrupt);
        emitter.onError(ignored -> reader.interrupt());
        reader.start();
        return emitter;
    }

    private void stream(SseEmitter emitter, String runId, long after) {
        long last = after;
        Instant gapSince = null;
        Instant lastSent = Instant.now();
        try {
            while (!Thread.currentThread().isInterrupted()) {
                // Read the state first so that events saved while the run ends are still delivered.
                boolean ended = ended(runId);
                List<AgentEvent> events = store.eventsAfter(runId, last);
                boolean sent = false;
                for (AgentEvent event : events) {
                    // Concurrent writers can save a later sequence first; give the earlier one time to land.
                    if (event.sequence() != last + 1) {
                        if (gapSince == null) {
                            gapSince = Instant.now();
                        }
                        if (gapSince.plus(GAP_PATIENCE).isAfter(Instant.now())) {
                            break;
                        }
                    }
                    gapSince = null;
                    emitter.send(SseEmitter.event().id(Long.toString(event.sequence())).name(event.type())
                            .data(event.data()));
                    last = event.sequence();
                    lastSent = Instant.now();
                    sent = true;
                }
                if (sent) {
                    continue;
                }
                if (events.isEmpty() && ended) {
                    break;
                }
                if (lastSent.plus(PING_INTERVAL).isBefore(Instant.now())) {
                    emitter.send(SseEmitter.event().comment("ping"));
                    lastSent = Instant.now();
                }
                synchronized (signal) {
                    signal.wait(POLL_MILLIS);
                }
            }
            emitter.complete();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        } catch (IOException | IllegalStateException exception) {
            // The browser went away; it resumes from its last event id.
        } catch (RuntimeException exception) {
            emitter.completeWithError(exception);
        }
    }

    private boolean ended(String runId) {
        return store.find(runId)
                .map(run -> run.status.terminal()
                        && (run.finishedAt == null || run.finishedAt.plus(GAP_PATIENCE).isBefore(Instant.now())))
                .orElse(true);
    }
}
