package com.example.framepost.admin;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.example.framepost.billing.ChatBilling;
import com.example.framepost.billing.ChatBillingService;
import com.example.framepost.billing.CreditLedgerEntry;
import com.example.framepost.billing.CreditLot;
import com.example.framepost.billing.CreditService;
import com.example.framepost.billing.GenerationBilling;
import com.example.framepost.billing.GenerationBillingService;
import com.example.framepost.billing.GenerationBillingService.TaskQuery;
import com.example.framepost.billing.SubscriptionPlan;
import com.example.framepost.billing.SubscriptionRequest;
import com.example.framepost.billing.SubscriptionService;
import com.example.framepost.billing.SubscriptionService.PlanInput;
import com.example.framepost.generation.ContentGeneration.Status;

/** Admin view of plans, plan requests, credit adjustments and billing, including USD amounts. */
@RestController
@RequestMapping("/api/admin")
public class AdminBillingController {

    private static final int MAX_PAGE_SIZE = 100;

    private final AdminAuthService auth;
    private final SubscriptionService subscriptions;
    private final CreditService credits;
    private final GenerationBillingService billing;
    private final ChatBillingService chatBilling;

    public AdminBillingController(AdminAuthService auth, SubscriptionService subscriptions, CreditService credits,
            GenerationBillingService billing, ChatBillingService chatBilling) {
        this.auth = auth;
        this.subscriptions = subscriptions;
        this.credits = credits;
        this.billing = billing;
        this.chatBilling = chatBilling;
    }

    @GetMapping("/subscription-plans")
    public List<SubscriptionPlan> plans(HttpServletRequest request) {
        requireAdmin(request);
        return subscriptions.plans(false);
    }

    @PostMapping("/subscription-plans")
    public SubscriptionPlan createPlan(@RequestBody PlanInput body, HttpServletRequest request) {
        requireAdmin(request);
        return subscriptions.createPlan(body);
    }

    @PutMapping("/subscription-plans/{id}")
    public SubscriptionPlan updatePlan(@PathVariable String id, @RequestBody PlanInput body,
            HttpServletRequest request) {
        requireAdmin(request);
        return subscriptions.updatePlan(id, body);
    }

    @GetMapping("/subscription-requests")
    public List<SubscriptionRequest> requests(
            @RequestParam(required = false) SubscriptionRequest.Status status, HttpServletRequest request) {
        requireAdmin(request);
        return subscriptions.adminRequests(status);
    }

    public record DecisionBody(String note) {
    }

    @PostMapping("/subscription-requests/{id}/approve")
    public SubscriptionRequest approve(@PathVariable String id, @RequestBody(required = false) DecisionBody body,
            HttpServletRequest request) {
        AdminUser admin = requireAdmin(request);
        return subscriptions.approve(id, admin.username(), body == null ? null : body.note());
    }

    @PostMapping("/subscription-requests/{id}/reject")
    public SubscriptionRequest reject(@PathVariable String id, @RequestBody(required = false) DecisionBody body,
            HttpServletRequest request) {
        AdminUser admin = requireAdmin(request);
        return subscriptions.reject(id, admin.username(), body == null ? null : body.note());
    }

    public record AdjustBody(String userId, long credits, String note, Integer validityDays) {
    }

    public record AdminBalance(String userId, long credits, long debt, List<CreditLot> lots) {
    }

    /** Adds credits (positive) or removes them (negative). Added credits may carry an expiry. */
    @PostMapping("/credits/adjust")
    public AdminBalance adjust(@RequestBody AdjustBody body, HttpServletRequest request) {
        AdminUser admin = requireAdmin(request);
        if (body == null || body.userId() == null || body.userId().isBlank() || body.credits() == 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "userId and a non-zero credits amount are required");
        }
        if (body.note() == null || body.note().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A note is required for adjustments");
        }
        if (body.validityDays() != null && body.validityDays() <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "validityDays must be positive");
        }
        if (body.credits() > 0) {
            Instant expiresAt = body.validityDays() == null ? null
                    : Instant.now().plus(Duration.ofDays(body.validityDays()));
            credits.grant(new CreditService.Grant(body.userId(), body.credits(), CreditLot.Source.ADJUSTMENT,
                    CreditLedgerEntry.Type.ADJUSTMENT, expiresAt, null, null, body.note().trim(), admin.username(),
                    "adjust-" + java.util.UUID.randomUUID()));
        } else {
            credits.deduct(body.userId(), -body.credits(), body.note().trim(), admin.username());
        }
        return balance(body.userId(), request);
    }

    @GetMapping("/credits/{userId}")
    public AdminBalance balance(@PathVariable String userId, HttpServletRequest request) {
        requireAdmin(request);
        return new AdminBalance(userId, credits.balance(userId), credits.debt(userId), credits.activeLots(userId));
    }

    public record AdminTaskRow(
            String id,
            String userId,
            Instant startedAt,
            String taskName,
            String provider,
            String workflowKey,
            String generationType,
            String status,
            Long durationMs,
            Long billableDurationMs,
            Long estimatedCredits,
            Long actualCredits,
            Long varianceCredits,
            BigDecimal estimatedUsd,
            BigDecimal actualUsd,
            String providerCoins,
            String priceAccuracy,
            String estimateBasis,
            String source,
            String creditState,
            String error,
            BigDecimal markupPercent
    ) {
        static AdminTaskRow from(GenerationBilling row) {
            var estimate = row.estimate();
            var actual = row.actual();
            return new AdminTaskRow(row.id(), row.userId(), row.startedAt(), row.taskName(),
                    row.provider() == null ? null : row.provider().name(), row.workflowKey(),
                    row.generationType() == null ? null : row.generationType().name(),
                    row.status() == null ? null : row.status().name(), row.durationMs(), row.billableDurationMs(),
                    estimate == null ? null : estimate.credits(), actual == null ? null : actual.credits(),
                    row.varianceCredits(), estimate == null ? null : estimate.costUsd(),
                    actual == null ? null : actual.providerCostUsd(), actual == null ? null : actual.providerCoins(),
                    estimate == null || estimate.priceAccuracy() == null ? null : estimate.priceAccuracy().name(),
                    estimate == null ? null : estimate.basis(), row.source() == null ? null : row.source().name(),
                    row.creditState() == null ? null : row.creditState().name(), row.error(),
                    estimate == null ? null : estimate.markupPercent());
        }
    }

    public record AdminTaskPage(List<AdminTaskRow> items, long total, int page, int size,
            GenerationBillingService.Totals totals) {
    }

    @GetMapping("/billing/tasks")
    public AdminTaskPage tasks(
            @RequestParam(required = false) String userId,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String workflowKey,
            @RequestParam(required = false) Status status,
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            HttpServletRequest request
    ) {
        requireAdmin(request);
        TaskQuery query = new TaskQuery(userId, q, workflowKey, status, from, to);
        int pageSize = Math.max(1, Math.min(size, MAX_PAGE_SIZE));
        int pageIndex = Math.max(0, page);
        return new AdminTaskPage(
                billing.find(query, pageIndex, pageSize).stream().map(AdminTaskRow::from).toList(),
                billing.count(query), pageIndex, pageSize, billing.totals(query));
    }

    public record AdminChatPage(List<ChatBilling> items, long total, int page, int size,
            ChatBillingService.ChatTotals totals) {
    }

    @GetMapping("/billing/chat")
    public AdminChatPage chat(
            @RequestParam(required = false) String userId,
            @RequestParam(required = false) String model,
            @RequestParam(required = false) ChatBilling.Status status,
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            HttpServletRequest request
    ) {
        requireAdmin(request);
        ChatBillingService.ChatQuery query = new ChatBillingService.ChatQuery(userId, model, status, from, to);
        int pageSize = Math.max(1, Math.min(size, MAX_PAGE_SIZE));
        int pageIndex = Math.max(0, page);
        return new AdminChatPage(chatBilling.find(query, pageIndex, pageSize), chatBilling.count(query), pageIndex,
                pageSize, chatBilling.totals(query));
    }

    private AdminUser requireAdmin(HttpServletRequest request) {
        String token = null;
        if (request.getCookies() != null) {
            for (Cookie cookie : request.getCookies()) {
                if (AdminAuthService.COOKIE_NAME.equals(cookie.getName())) {
                    token = cookie.getValue();
                    break;
                }
            }
        }
        return auth.requireSession(token);
    }
}
