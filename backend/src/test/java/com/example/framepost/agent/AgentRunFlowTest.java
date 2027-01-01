package com.example.framepost.agent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;

import com.mongodb.client.MongoClients;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Assumptions;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.server.ResponseStatusException;

import com.example.framepost.auth.User;
import com.example.framepost.billing.ChatBilling;
import com.example.framepost.billing.ChatBillingService;
import com.example.framepost.billing.CreditEstimator;
import com.example.framepost.chat.ChatConversation;
import com.example.framepost.chat.ChatMessageRepository;
import com.example.framepost.chat.ChatUsage;
import com.example.framepost.chat.OpenAiClient;
import com.example.framepost.generation.ContentGeneration;
import com.example.framepost.generation.GenerationResponse;
import com.example.framepost.generation.GenerationService;
import com.example.framepost.image.ImageGenerationService;

/**
 * Runs the real store, runner and engine against a local MongoDB, with the model, billing and providers
 * mocked. Skipped when MongoDB is not running.
 */
@SpringBootTest(properties = {
        "spring.mongodb.uri=mongodb://localhost:27017/framepost-agent-test",
        "spring.mongodb.database=framepost-agent-test",
        "framepost.agent.enabled=true"
})
class AgentRunFlowTest {

    private static final String MODEL = "gpt-6-luna";

    @Autowired
    private AgentRunService runs;
    @Autowired
    private AgentStore store;
    @Autowired
    private ApprovalPolicy policy;
    @Autowired
    private MongoTemplate mongo;
    @Autowired
    private ChatMessageRepository messages;
    @Autowired
    private AgentLimitsService limits;

    @MockitoBean
    private OpenAiClient openAi;
    @MockitoBean
    private ChatBillingService billing;
    @MockitoBean
    private ImageGenerationService images;
    @MockitoBean
    private GenerationService generations;
    @MockitoBean
    private CreditEstimator estimator;

    private final ConcurrentLinkedQueue<OpenAiClient.ModelTurn> turns = new ConcurrentLinkedQueue<>();
    private final AtomicBoolean generated = new AtomicBoolean();
    private User user;
    private String conversationId;

    @BeforeAll
    static void requireMongo() {
        try (var client = MongoClients.create("mongodb://localhost:27017/?serverSelectionTimeoutMS=1000")) {
            client.getDatabase("framepost-agent-test").drop();
        } catch (RuntimeException exception) {
            Assumptions.abort("MongoDB is not running on localhost:27017");
        }
    }

    @BeforeEach
    void setUp() {
        assertEquals("framepost-agent-test", mongo.getDb().getName());
        String id = UUID.randomUUID().toString();
        user = mongo.insert(new User(id, "agent-" + id, "x", Instant.now()));
        conversationId = conversation();

        ChatBilling charge = new ChatBilling("b", id, conversationId, MODEL, ChatBilling.Status.COMPLETED,
                Instant.now(), 1, 0, 1, BigDecimal.ZERO, 1, 0, null, null, null);
        when(billing.charge(anyString(), anyString(), anyString(), any(), any())).thenReturn(charge);
        when(openAi.completeTurn(anyString(), any(), any(), any())).thenAnswer(call -> {
            OpenAiClient.ModelTurn turn = turns.remove();
            if (turn.toolCalls().isEmpty()) {
                call.<java.util.function.Consumer<String>>getArgument(3).accept(turn.text());
            }
            return turn;
        });
        when(images.availableModels()).thenReturn(List.of("image-model"));
        when(estimator.credits(anyString(), any())).thenReturn(10L);
        when(generations.estimateCatalog(anyString(), any())).thenReturn(new GenerationService.GenerationEstimate(
                "gpt-image", null, BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ONE, 1, null, null));
        when(generations.get(any(), any(), anyString())).thenAnswer(call -> {
            if (!generated.get()) {
                throw new ResponseStatusException(org.springframework.http.HttpStatus.NOT_FOUND, "Not found");
            }
            return completed(call.getArgument(2));
        });
        doAnswer(call -> {
            generated.set(true);
            return null;
        }).when(images).generate(anyString(), any(), any(), anyString(), anyString(), anyString(), anyString(),
                anyInt(), any(), any(), any(), any());
    }

    @Test
    void answersAndReleasesTheConversation() {
        turns.add(text("Hello there"));

        var run = start(AgentMode.ASK);
        var done = await(run.id(), view -> view.status() == AgentRunStatus.COMPLETED);

        assertEquals("Hello there", messages.findById(done.replyMessageId()).orElseThrow().content());
        assertTrue(store.active(conversationId).isEmpty());
        assertFalse(store.eventsAfter(run.id(), 0).isEmpty());
    }

    @Test
    void paidCallWaitsForApprovalAndIsSubmittedOnce() {
        turns.add(toolCall("c1", "generate_image", "{\"prompt\":\"a fox\"}"));
        turns.add(text("Done"));

        var run = start(AgentMode.ASK);
        await(run.id(), view -> view.status() == AgentRunStatus.WAITING_APPROVAL);
        verify(images, times(0)).generate(anyString(), any(), any(), anyString(), anyString(), anyString(),
                anyString(), anyInt(), any(), any(), any(), any());

        runs.approve(user, run.id(), run.id() + ":c1");
        assertThrows(ResponseStatusException.class, () -> runs.approve(user, run.id(), run.id() + ":c1"));
        var done = await(run.id(), view -> view.status() == AgentRunStatus.COMPLETED);

        assertEquals(AgentAction.Status.SUCCEEDED, done.actions().getFirst().status());
        verify(images, times(1)).generate(anyString(), any(), any(), anyString(), anyString(), anyString(),
                anyString(), anyInt(), any(), any(), any(), any());
    }

    @Test
    void rejectedCallSpendsNothing() {
        turns.add(toolCall("c1", "generate_image", "{\"prompt\":\"a fox\"}"));
        turns.add(text("Okay"));

        var run = start(AgentMode.ASK);
        await(run.id(), view -> view.status() == AgentRunStatus.WAITING_APPROVAL);
        runs.reject(user, run.id(), run.id() + ":c1", "Not that one");
        var done = await(run.id(), view -> view.status() == AgentRunStatus.COMPLETED);

        assertEquals(AgentAction.Status.REJECTED, done.actions().getFirst().status());
        verify(images, times(0)).generate(anyString(), any(), any(), anyString(), anyString(), anyString(),
                anyString(), anyInt(), any(), any(), any(), any());
    }

    @Test
    void approvedBudgetCoversCallsWithoutAsking() {
        turns.add(toolCall("b1", "request_budget",
                "{\"steps\":[{\"description\":\"One image\",\"tool\":\"generate_image\","
                        + "\"arguments\":{\"prompt\":\"a fox\"}}]}"));
        turns.add(toolCall("c1", "generate_image", "{\"prompt\":\"a fox\"}"));
        turns.add(text("Done"));

        var run = start(AgentMode.BUDGET);
        await(run.id(), view -> view.status() == AgentRunStatus.WAITING_APPROVAL && view.budgetRequest() != null);
        runs.decideBudget(user, run.id(), true, 15L, null);
        var done = await(run.id(), view -> view.status() == AgentRunStatus.COMPLETED);

        assertTrue(done.actions().getFirst().approved());
        assertEquals(10, done.budget().committed());
    }

    @Test
    void queuedMessageStartsTheNextRunAndCanBeRemoved() {
        turns.add(toolCall("c1", "generate_image", "{\"prompt\":\"a fox\"}"));
        turns.add(text("Done"));
        turns.add(text("Second reply"));

        var run = start(AgentMode.ASK);
        await(run.id(), view -> view.status() == AgentRunStatus.WAITING_APPROVAL);
        var view = runs.send(user, run.id(), "remove me", AgentRunService.SendMode.QUEUE);
        view = runs.removeQueued(user, run.id(), view.queued().getFirst().id());
        assertTrue(view.queued().isEmpty());
        runs.send(user, run.id(), "and then this", AgentRunService.SendMode.QUEUE);
        runs.approve(user, run.id(), run.id() + ":c1");

        awaitCondition(() -> runs.runs(user, conversationId).stream()
                .filter(each -> each.status() == AgentRunStatus.COMPLETED).count() == 2);
    }

    @Test
    void steeringReplacesWhatTheRunWasWaitingFor() {
        turns.add(toolCall("c1", "generate_image", "{\"prompt\":\"a fox\"}"));
        turns.add(text("Changed course"));

        var run = start(AgentMode.ASK);
        await(run.id(), view -> view.status() == AgentRunStatus.WAITING_APPROVAL);
        runs.send(user, run.id(), "No image, just describe it", AgentRunService.SendMode.STEER);
        var done = await(run.id(), view -> view.status() == AgentRunStatus.COMPLETED);

        assertTrue(done.steering().isEmpty());
        assertEquals(AgentAction.Status.REJECTED, done.actions().getFirst().status());
    }

    @Test
    void oneActiveRunPerConversationAndCancelFreesIt() {
        turns.add(toolCall("c1", "generate_image", "{\"prompt\":\"a fox\"}"));

        var run = start(AgentMode.ASK);
        await(run.id(), view -> view.status() == AgentRunStatus.WAITING_APPROVAL);
        var conflict = assertThrows(ResponseStatusException.class, () -> start(AgentMode.ASK));
        assertEquals(409, conflict.getStatusCode().value());

        var cancelled = runs.cancel(user, run.id());

        assertEquals(AgentRunStatus.CANCELLED, cancelled.status());
        assertEquals(AgentAction.Status.CANCELLED, cancelled.actions().getFirst().status());
        assertTrue(store.active(conversationId).isEmpty());
    }

    @Test
    void adminLimitsApplyToNewRunsAndInvalidUpdatesSaveNothing() {
        assertThrows(ResponseStatusException.class,
                () -> limits.update(Map.of("paidCalls", 3L, "retries", 99L), "admin"));
        assertFalse(limits.views().stream().anyMatch(AgentLimitsService.LimitView::custom));

        limits.update(Map.of("paidCalls", 3L), "admin");
        assertEquals(3, limits.forNewRun().paidCalls());

        var reset = new java.util.HashMap<String, Long>();
        reset.put("paidCalls", null);
        limits.update(reset, "admin");
        assertEquals(10, limits.forNewRun().paidCalls());
    }

    @Test
    void concurrentReservationsCannotOverspendABudget() {
        AgentRun run = new AgentRun();
        run.id = UUID.randomUUID().toString();
        run.status = AgentRunStatus.WAITING_INPUT;
        run.mode = AgentMode.BUDGET;
        run.budget = new AgentRun.Budget(25, 0, List.of("generate_image"), Instant.now().plusSeconds(60));
        store.insert(run);
        AtomicInteger reserved = new AtomicInteger();

        var threads = java.util.stream.IntStream.range(0, 12)
                .mapToObj(index -> Thread.ofVirtual().start(() -> {
                    if (policy.reserve(run, "generate_image", "gpt-image", 10L)) {
                        reserved.incrementAndGet();
                    }
                }))
                .toList();
        threads.forEach(thread -> {
            try {
                thread.join();
            } catch (InterruptedException exception) {
                throw new AssertionError(exception);
            }
        });

        assertEquals(2, reserved.get());
        assertEquals(20, store.find(run.id).orElseThrow().budget.committed());
        store.updateIf(run.id, List.of(AgentRunStatus.WAITING_INPUT),
                new Update().set("status", AgentRunStatus.CANCELLED));
    }

    private String conversation() {
        String id = UUID.randomUUID().toString();
        mongo.insert(new ChatConversation(id, user.id(), null, "Test", MODEL, Instant.now(), Instant.now()));
        return id;
    }

    private AgentRunService.RunView start(AgentMode mode) {
        return runs.start(user, null, conversationId,
                new AgentRunService.StartRequest("Make something", MODEL, mode, null, List.of(), null, null),
                List.of());
    }

    private AgentRunService.RunView await(String runId, Predicate<AgentRunService.RunView> condition) {
        awaitCondition(() -> condition.test(runs.get(user, runId)));
        return runs.get(user, runId);
    }

    private static void awaitCondition(java.util.function.BooleanSupplier condition) {
        Instant deadline = Instant.now().plus(Duration.ofSeconds(20));
        while (!condition.getAsBoolean()) {
            assertTrue(Instant.now().isBefore(deadline), "Timed out waiting for the run");
            try {
                Thread.sleep(100);
            } catch (InterruptedException exception) {
                throw new AssertionError(exception);
            }
        }
    }

    private static OpenAiClient.ModelTurn text(String reply) {
        return new OpenAiClient.ModelTurn(List.of(), List.of(), reply, new ChatUsage(1, 1, 2));
    }

    private static OpenAiClient.ModelTurn toolCall(String callId, String name, String arguments) {
        String item = "{\"type\":\"function_call\",\"call_id\":\"" + callId + "\",\"name\":\"" + name + "\"}";
        return new OpenAiClient.ModelTurn(List.of(item), List.of(new OpenAiClient.ToolCall(callId, name, arguments)),
                "", new ChatUsage(1, 1, 2));
    }

    private static GenerationResponse completed(String id) {
        return new GenerationResponse(id, null, ContentGeneration.Provider.values()[0],
                ContentGeneration.MediaType.IMAGE, "gpt-image", null, Map.of(), ContentGeneration.Status.COMPLETED,
                null, Instant.now(), null, null, List.of(), List.of());
    }
}
