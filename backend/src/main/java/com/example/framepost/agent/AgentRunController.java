package com.example.framepost.agent;

import java.util.List;
import java.util.Map;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import com.example.framepost.agent.AgentRunService.RunView;
import com.example.framepost.agent.AgentRunService.StartRequest;
import com.example.framepost.auth.AuthService;
import com.example.framepost.auth.User;
import com.example.framepost.chat.ChatFocus;

@RestController
@RequestMapping("/api")
public class AgentRunController {

    private static final String SESSION_COOKIE = "framepost_session";

    public record MessageRequest(String content, AgentRunService.SendMode mode) {
    }

    public record ActionRequest(String decision, Map<String, Object> params, String instructions) {
    }

    public record BudgetDecision(boolean approve, Long maxCredits, String instructions) {
    }

    public record AnswerRequest(String answer) {
    }

    private final AgentRunService runs;
    private final AgentEventStream events;
    private final AuthService auth;

    public AgentRunController(AgentRunService runs, AgentEventStream events, AuthService auth) {
        this.runs = runs;
        this.events = events;
        this.auth = auth;
    }

    @GetMapping("/agent/status")
    public Map<String, Boolean> status(HttpServletRequest request) {
        return Map.of("enabled", runs.enabled(user(request)));
    }

    @GetMapping("/agent/active-runs")
    public List<AgentRunService.ActiveRun> activeRuns(HttpServletRequest request) {
        return runs.activeRuns(user(request));
    }

    @PostMapping(value = { "/chats/{conversationId}/runs", "/pages/{pageId}/chats/{conversationId}/runs" },
            consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.ACCEPTED)
    public RunView start(@PathVariable(required = false) String pageId, @PathVariable String conversationId,
            @RequestBody StartRequest body, HttpServletRequest request) {
        return runs.start(user(request), pageId, conversationId, body, List.of());
    }

    @PostMapping(value = { "/chats/{conversationId}/runs", "/pages/{pageId}/chats/{conversationId}/runs" },
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.ACCEPTED)
    public RunView startWithFiles(@PathVariable(required = false) String pageId,
            @PathVariable String conversationId,
            @RequestParam(required = false) String content,
            @RequestParam String model,
            @RequestParam(required = false) AgentMode mode,
            @RequestParam(required = false) String focusType,
            @RequestParam(required = false) String focusId,
            @RequestParam(required = false) List<String> attachmentKeys,
            @RequestParam(required = false) List<MultipartFile> attachments,
            HttpServletRequest request) {
        return runs.start(user(request), pageId, conversationId,
                new StartRequest(content, model, mode,
                        focusType == null ? null : new ChatFocus(focusType, focusId), attachmentKeys, null, null),
                attachments == null ? List.of() : attachments);
    }

    @PutMapping({ "/chats/{conversationId}/focus", "/pages/{pageId}/chats/{conversationId}/focus" })
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void focus(@PathVariable(required = false) String pageId, @PathVariable String conversationId,
            @RequestBody ChatFocus body, HttpServletRequest request) {
        runs.setFocus(user(request), pageId, conversationId, body);
    }

    @GetMapping({ "/chats/{conversationId}/runs", "/pages/{pageId}/chats/{conversationId}/runs" })
    public List<RunView> list(@PathVariable String conversationId, HttpServletRequest request) {
        return runs.runs(user(request), conversationId);
    }

    /** The conversation's unfinished run, or an empty body. */
    @GetMapping({ "/chats/{conversationId}/runs/active", "/pages/{pageId}/chats/{conversationId}/runs/active" })
    public RunView active(@PathVariable String conversationId, HttpServletRequest request) {
        return runs.active(user(request), conversationId);
    }

    @GetMapping("/runs/{runId}")
    public RunView get(@PathVariable String runId, HttpServletRequest request) {
        return runs.get(user(request), runId);
    }

    @GetMapping(value = "/runs/{runId}/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter events(@PathVariable String runId,
            @RequestHeader(value = "Last-Event-ID", required = false) String lastEventId,
            @RequestParam(required = false, defaultValue = "0") long after,
            HttpServletRequest request) {
        runs.require(user(request), runId);
        long sequence = lastEventId != null && lastEventId.matches("\\d{1,18}")
                ? Long.parseLong(lastEventId) : after;
        return events.subscribe(runId, sequence);
    }

    @PostMapping("/runs/{runId}/cancel")
    public RunView cancel(@PathVariable String runId, HttpServletRequest request) {
        return runs.cancel(user(request), runId);
    }

    @PostMapping("/runs/{runId}/messages")
    public RunView message(@PathVariable String runId, @RequestBody MessageRequest body, HttpServletRequest request) {
        return runs.send(user(request), runId, body.content(),
                body.mode() == null ? AgentRunService.SendMode.STEER : body.mode());
    }

    @DeleteMapping("/runs/{runId}/messages/{followUpId}")
    public RunView removeMessage(@PathVariable String runId, @PathVariable String followUpId,
            HttpServletRequest request) {
        return runs.removeQueued(user(request), runId, followUpId);
    }

    @PostMapping("/runs/{runId}/actions/{callId}")
    public RunView decide(@PathVariable String runId, @PathVariable String callId, @RequestBody ActionRequest body,
            HttpServletRequest request) {
        User user = user(request);
        String actionId = runId + ":" + callId;
        return switch (body.decision() == null ? "" : body.decision()) {
            case "approve" -> runs.approve(user, runId, actionId);
            case "edit" -> runs.edit(user, runId, actionId, body.params());
            case "reject" -> runs.reject(user, runId, actionId, body.instructions());
            default -> throw new org.springframework.web.server.ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Unknown decision");
        };
    }

    @PostMapping("/runs/{runId}/budget")
    public RunView budget(@PathVariable String runId, @RequestBody BudgetDecision body, HttpServletRequest request) {
        return runs.decideBudget(user(request), runId, body.approve(), body.maxCredits(), body.instructions());
    }

    @PostMapping("/runs/{runId}/proposals/{callId}/applied")
    public void proposalApplied(@PathVariable String runId, @PathVariable String callId, HttpServletRequest request) {
        runs.proposalApplied(user(request), runId, callId);
    }

    @PostMapping("/runs/{runId}/answers")
    public RunView answer(@PathVariable String runId, @RequestBody AnswerRequest body, HttpServletRequest request) {
        return runs.answer(user(request), runId, body.answer());
    }

    private User user(HttpServletRequest request) {
        String token = null;
        if (request.getCookies() != null) {
            for (Cookie cookie : request.getCookies()) {
                if (SESSION_COOKIE.equals(cookie.getName())) {
                    token = cookie.getValue();
                    break;
                }
            }
        }
        return auth.findBySession(token);
    }
}
