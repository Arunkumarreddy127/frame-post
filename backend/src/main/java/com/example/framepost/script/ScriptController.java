package com.example.framepost.script;

import java.util.List;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import com.example.framepost.auth.AuthService;
import com.example.framepost.auth.User;
import com.example.framepost.script.ScriptService.AssetMetaRequest;
import com.example.framepost.script.ScriptService.AssetMetaResponse;
import com.example.framepost.script.ScriptService.MessageResponse;
import com.example.framepost.script.ScriptService.ScriptRequest;
import com.example.framepost.script.ScriptService.ScriptResponse;
import com.example.framepost.script.ScriptService.StreamRequest;
import com.example.framepost.script.ScriptService.VersionRequest;
import com.example.framepost.script.ScriptService.VersionResponse;
import com.example.framepost.script.ScriptService.VersionSummary;

/** Script API for a creation. Each route also exists under {@code /api/pages/{pageId}} to scope it to one page. */
@RestController
@RequestMapping("/api")
public class ScriptController {

    private static final String COOKIE_NAME = "framepost_session";

    private final ScriptService service;
    private final AuthService authService;

    public ScriptController(ScriptService service, AuthService authService) {
        this.service = service;
        this.authService = authService;
    }

    @GetMapping({"/creations/{id}/script", "/pages/{pageId}/creations/{id}/script"})
    public ScriptResponse get(
            @PathVariable(required = false) String pageId, @PathVariable String id, HttpServletRequest request) {
        return service.get(currentUser(request), pageId, id);
    }

    @PutMapping({"/creations/{id}/script", "/pages/{pageId}/creations/{id}/script"})
    public ScriptResponse save(
            @PathVariable(required = false) String pageId,
            @PathVariable String id,
            @RequestBody ScriptRequest body,
            HttpServletRequest request) {
        return service.save(currentUser(request), pageId, id, body);
    }

    @GetMapping({"/creations/{id}/script/versions", "/pages/{pageId}/creations/{id}/script/versions"})
    public List<VersionSummary> listVersions(
            @PathVariable(required = false) String pageId, @PathVariable String id, HttpServletRequest request) {
        return service.listVersions(currentUser(request), pageId, id);
    }

    @PostMapping({"/creations/{id}/script/versions", "/pages/{pageId}/creations/{id}/script/versions"})
    public ResponseEntity<VersionSummary> saveVersion(
            @PathVariable(required = false) String pageId,
            @PathVariable String id,
            @RequestBody(required = false) VersionRequest body,
            HttpServletRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(service.saveVersion(currentUser(request), pageId, id, body));
    }

    @GetMapping({"/creations/{id}/script/versions/{number}", "/pages/{pageId}/creations/{id}/script/versions/{number}"})
    public VersionResponse getVersion(
            @PathVariable(required = false) String pageId,
            @PathVariable String id,
            @PathVariable int number,
            HttpServletRequest request) {
        return service.getVersion(currentUser(request), pageId, id, number);
    }

    @PostMapping({
        "/creations/{id}/script/versions/{number}/restore",
        "/pages/{pageId}/creations/{id}/script/versions/{number}/restore"
    })
    public ScriptResponse restoreVersion(
            @PathVariable(required = false) String pageId,
            @PathVariable String id,
            @PathVariable int number,
            HttpServletRequest request) {
        return service.restoreVersion(currentUser(request), pageId, id, number);
    }

    @GetMapping({"/creations/{id}/script/messages", "/pages/{pageId}/creations/{id}/script/messages"})
    public List<MessageResponse> listMessages(
            @PathVariable(required = false) String pageId, @PathVariable String id, HttpServletRequest request) {
        return service.listMessages(currentUser(request), pageId, id);
    }

    @DeleteMapping({"/creations/{id}/script/messages", "/pages/{pageId}/creations/{id}/script/messages"})
    public ResponseEntity<Void> clearMessages(
            @PathVariable(required = false) String pageId, @PathVariable String id, HttpServletRequest request) {
        service.clearMessages(currentUser(request), pageId, id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping(
            value = {"/creations/{id}/script/messages/stream", "/pages/{pageId}/creations/{id}/script/messages/stream"},
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(
            @PathVariable(required = false) String pageId,
            @PathVariable String id,
            @RequestBody StreamRequest body,
            HttpServletRequest request) {
        return service.streamMessage(currentUser(request), pageId, id, body);
    }

    @GetMapping({"/creations/{id}/asset-meta", "/pages/{pageId}/creations/{id}/asset-meta"})
    public List<AssetMetaResponse> listAssetMeta(
            @PathVariable(required = false) String pageId, @PathVariable String id, HttpServletRequest request) {
        return service.listAssetMeta(currentUser(request), pageId, id);
    }

    @PutMapping({"/creations/{id}/items/{itemId}/meta", "/pages/{pageId}/creations/{id}/items/{itemId}/meta"})
    public AssetMetaResponse saveAssetMeta(
            @PathVariable(required = false) String pageId,
            @PathVariable String id,
            @PathVariable String itemId,
            @RequestBody AssetMetaRequest body,
            HttpServletRequest request) {
        return service.saveAssetMeta(currentUser(request), pageId, id, itemId, body);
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
