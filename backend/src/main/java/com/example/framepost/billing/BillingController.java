package com.example.framepost.billing;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.example.framepost.auth.AuthService;
import com.example.framepost.auth.User;
import com.example.framepost.billing.ChatBillingService.ChatQuery;
import com.example.framepost.billing.GenerationBillingService.TaskQuery;
import com.example.framepost.generation.ContentGeneration.Status;

/** The signed-in user's credits, task history and plan requests. Responses show credits only, never USD. */
@RestController
@RequestMapping("/api")
public class BillingController {

    private static final String COOKIE_NAME = "framepost_session";
    private static final int MAX_PAGE_SIZE = 100;

    private final AuthService authService;
    private final CreditService credits;
    private final GenerationBillingService billing;
    private final ChatBillingService chatBilling;
    private final SubscriptionService subscriptions;

    public BillingController(AuthService authService, CreditService credits, GenerationBillingService billing,
            ChatBillingService chatBilling, SubscriptionService subscriptions) {
        this.authService = authService;
        this.credits = credits;
        this.billing = billing;
        this.chatBilling = chatBilling;
        this.subscriptions = subscriptions;
    }

    public record TaskRow(
            String id,
            Instant startedAt,
            String taskName,
            String generationType,
            String status,
            Long durationMs,
            Long billableDurationMs,
            Long estimatedCredits,
            Long actualCredits,
            String error
    ) {
        static TaskRow from(GenerationBilling row) {
            return new TaskRow(row.id(), row.startedAt(), row.taskName(),
                    row.generationType() == null ? null : row.generationType().name(),
                    row.status() == null ? null : row.status().name(), row.durationMs(), row.billableDurationMs(),
                    row.estimate() == null ? null : row.estimate().credits(),
                    row.actual() == null ? null : row.actual().credits(), row.error());
        }
    }

    public record TaskTotals(long records, long billableDurationMs, long estimatedCredits, long actualCredits) {
    }

    public record TaskPage(List<TaskRow> items, long total, int page, int size, TaskTotals totals) {
    }

    @GetMapping("/billing/tasks")
    public TaskPage tasks(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String workflowKey,
            @RequestParam(required = false) Status status,
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            HttpServletRequest request
    ) {
        User user = currentUser(request);
        TaskQuery query = new TaskQuery(user.id(), q, workflowKey, status, from, to);
        int pageSize = Math.max(1, Math.min(size, MAX_PAGE_SIZE));
        int pageIndex = Math.max(0, page);
        var totals = billing.totals(query);
        return new TaskPage(
                billing.find(query, pageIndex, pageSize).stream().map(TaskRow::from).toList(),
                billing.count(query), pageIndex, pageSize,
                new TaskTotals(totals.records(), totals.billableDurationMs(), totals.estimatedCredits(),
                        totals.actualCredits()));
    }

    @GetMapping("/billing/tasks/export")
    public void export(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String workflowKey,
            @RequestParam(required = false) Status status,
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to,
            HttpServletRequest request,
            HttpServletResponse response
    ) throws IOException {
        User user = currentUser(request);
        List<GenerationBilling> rows = billing.findForExport(new TaskQuery(user.id(), q, workflowKey, status, from, to));
        response.setContentType("text/csv; charset=UTF-8");
        response.setHeader("Content-Disposition", "attachment; filename=\"task-billing.csv\"");
        StringBuilder csv = new StringBuilder(
                "Task ID,Start time,Task name,Type,Status,Duration (s),Billable duration (s),Estimated credits,Actual credits\n");
        for (TaskRow row : rows.stream().map(TaskRow::from).toList()) {
            csv.append(cell(row.id())).append(',').append(cell(row.startedAt())).append(',')
                    .append(cell(row.taskName())).append(',').append(cell(row.generationType())).append(',')
                    .append(cell(row.status())).append(',').append(seconds(row.durationMs())).append(',')
                    .append(seconds(row.billableDurationMs())).append(',').append(cell(row.estimatedCredits()))
                    .append(',').append(cell(row.actualCredits())).append('\n');
        }
        response.getOutputStream().write(csv.toString().getBytes(StandardCharsets.UTF_8));
    }

    public record ChatRow(String id, Instant createdAt, String conversationId, String model, String status,
            long inputTokens, long outputTokens, long credits, String error) {
        static ChatRow from(ChatBilling row) {
            return new ChatRow(row.id(), row.createdAt(), row.conversationId(), row.model(),
                    row.status() == null ? null : row.status().name(), row.inputTokens(), row.outputTokens(),
                    row.credits(), row.error());
        }
    }

    public record ChatTotals(long records, long inputTokens, long outputTokens, long credits) {
    }

    public record ChatPage(List<ChatRow> items, long total, int page, int size, ChatTotals totals) {
    }

    @GetMapping("/billing/chat")
    public ChatPage chat(
            @RequestParam(required = false) String model,
            @RequestParam(required = false) ChatBilling.Status status,
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            HttpServletRequest request
    ) {
        ChatQuery query = new ChatQuery(currentUser(request).id(), model, status, from, to);
        int pageSize = Math.max(1, Math.min(size, MAX_PAGE_SIZE));
        int pageIndex = Math.max(0, page);
        var totals = chatBilling.totals(query);
        return new ChatPage(
                chatBilling.find(query, pageIndex, pageSize).stream().map(ChatRow::from).toList(),
                chatBilling.count(query), pageIndex, pageSize,
                new ChatTotals(totals.records(), totals.inputTokens(), totals.outputTokens(), totals.credits()));
    }

    @GetMapping("/billing/chat/export")
    public void exportChat(
            @RequestParam(required = false) String model,
            @RequestParam(required = false) ChatBilling.Status status,
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to,
            HttpServletRequest request,
            HttpServletResponse response
    ) throws IOException {
        ChatQuery query = new ChatQuery(currentUser(request).id(), model, status, from, to);
        response.setContentType("text/csv; charset=UTF-8");
        response.setHeader("Content-Disposition", "attachment; filename=\"chat-billing.csv\"");
        StringBuilder csv = new StringBuilder(
                "Reply ID,Time,Conversation ID,Model,Status,Input tokens,Output tokens,Credits\n");
        for (ChatBilling row : chatBilling.findForExport(query)) {
            csv.append(cell(row.id())).append(',').append(cell(row.createdAt())).append(',')
                    .append(cell(row.conversationId())).append(',').append(cell(row.model())).append(',')
                    .append(cell(row.status())).append(',').append(row.inputTokens()).append(',')
                    .append(row.outputTokens()).append(',').append(row.credits()).append('\n');
        }
        response.getOutputStream().write(csv.toString().getBytes(StandardCharsets.UTF_8));
    }

    public record BalanceLot(long creditsRemaining, Instant expiresAt) {
    }

    public record Balance(long credits, long debt, List<BalanceLot> lots) {
    }

    @GetMapping("/credits/balance")
    public Balance balance(HttpServletRequest request) {
        User user = currentUser(request);
        return new Balance(credits.balance(user.id()), credits.debt(user.id()),
                credits.activeLots(user.id()).stream()
                        .map(lot -> new BalanceLot(lot.creditsRemaining(), lot.expiresAt())).toList());
    }

    public record LedgerRow(Instant createdAt, String type, long credits, Long balanceAfter, String note,
            String generationId, String planName) {
    }

    public record LedgerPage(List<LedgerRow> items, long total, int page, int size) {
    }

    @GetMapping("/credits/ledger")
    public LedgerPage ledger(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            HttpServletRequest request
    ) {
        User user = currentUser(request);
        int pageSize = Math.max(1, Math.min(size, MAX_PAGE_SIZE));
        int pageIndex = Math.max(0, page);
        return new LedgerPage(credits.ledger(user.id(), pageIndex, pageSize).stream()
                .map(entry -> new LedgerRow(entry.createdAt(), entry.type().name(), entry.credits(),
                        entry.balanceAfter(), entry.note(), entry.generationId(),
                        entry.payment() == null ? null : entry.payment().planName()))
                .toList(), credits.ledgerCount(user.id()), pageIndex, pageSize);
    }

    public record PlanView(String id, String name, String description, long credits, Integer creditValidityDays,
            String recurrence) {
    }

    @GetMapping("/subscription-plans")
    public List<PlanView> plans(HttpServletRequest request) {
        currentUser(request);
        return subscriptions.plans(true).stream()
                .map(plan -> new PlanView(plan.id(), plan.name(), plan.description(), plan.credits(),
                        plan.creditValidityDays(), plan.recurrence().name()))
                .toList();
    }

    public record RequestView(String id, String planId, String planName, long credits, String kind, String status,
            Instant createdAt, Instant decidedAt, String adminNote) {
        static RequestView from(SubscriptionRequest request) {
            return new RequestView(request.id(), request.planId(), request.planName(), request.credits(),
                    request.kind().name(), request.status().name(), request.createdAt(), request.decidedAt(),
                    request.adminNote());
        }
    }

    public record PlanRequestBody(String planId) {
    }

    @PostMapping("/subscription-requests")
    public RequestView requestPlan(@RequestBody PlanRequestBody body, HttpServletRequest request) {
        User user = currentUser(request);
        if (body == null || body.planId() == null || body.planId().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "planId is required");
        }
        return RequestView.from(subscriptions.request(user, body.planId()));
    }

    @GetMapping("/subscription-requests")
    public List<RequestView> myRequests(HttpServletRequest request) {
        return subscriptions.userRequests(currentUser(request).id()).stream().map(RequestView::from).toList();
    }

    @PostMapping("/subscription-requests/{id}/cancel")
    public RequestView cancelRequest(@PathVariable String id, HttpServletRequest request) {
        return RequestView.from(subscriptions.cancelRequest(currentUser(request), id));
    }

    public record SubscriptionView(String planId, String planName, String status, Instant currentPeriodEnd,
            boolean cancelAtPeriodEnd) {
    }

    @GetMapping("/subscriptions")
    public List<SubscriptionView> mySubscriptions(HttpServletRequest request) {
        return subscriptions.subscriptions(currentUser(request).id()).stream()
                .map(sub -> new SubscriptionView(sub.planId(), sub.planName(), sub.status().name(),
                        sub.currentPeriodEnd(), sub.cancelAtPeriodEnd()))
                .toList();
    }

    @PostMapping("/subscriptions/{planId}/cancel")
    public SubscriptionView cancelSubscription(@PathVariable String planId, HttpServletRequest request) {
        var sub = subscriptions.cancelAtPeriodEnd(currentUser(request).id(), planId);
        return new SubscriptionView(sub.planId(), sub.planName(), sub.status().name(), sub.currentPeriodEnd(),
                sub.cancelAtPeriodEnd());
    }

    static String seconds(Long millis) {
        return millis == null ? "" : BigDecimal.valueOf(millis, 3).stripTrailingZeros().toPlainString();
    }

    /** Quotes a CSV cell and neutralises spreadsheet formulas. */
    static String cell(Object value) {
        if (value == null) {
            return "";
        }
        String text = value.toString();
        if (!text.isEmpty() && "=+-@\t\r".indexOf(text.charAt(0)) >= 0 && !(value instanceof Number)) {
            text = "'" + text;
        }
        return "\"" + text.replace("\"", "\"\"") + "\"";
    }

    private User currentUser(HttpServletRequest request) {
        if (request.getCookies() != null) {
            for (Cookie cookie : request.getCookies()) {
                if (COOKIE_NAME.equals(cookie.getName())) {
                    return authService.findBySession(cookie.getValue());
                }
            }
        }
        throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication is required");
    }
}
