package com.example.framepost.production;

import java.util.Map;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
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

import com.example.framepost.auth.AuthService;
import com.example.framepost.auth.User;
import com.example.framepost.production.ProductionService.ProductionItemResponse;
import com.example.framepost.production.ProductionService.ProductionRequest;
import com.example.framepost.production.ProductionService.ProductionResponse;

/** Productions API for phase-1. Each route exists under /api and /api/pages/{pageId}. */
@RestController
@RequestMapping("/api")
public class ProductionController {

    private static final String COOKIE_NAME = "framepost_session";

    private final ProductionService service;
    private final ProductionBriefService briefs;
    private final AuthService authService;

    public ProductionController(ProductionService service, ProductionBriefService briefs, AuthService authService) {
        this.service = service;
        this.briefs = briefs;
        this.authService = authService;
    }

    @GetMapping({"/productions", "/pages/{pageId}/productions"})
    public java.util.List<ProductionResponse> list(
            @PathVariable(required = false) String pageId,
            HttpServletRequest request
    ) {
        return service.list(currentUser(request), pageId);
    }

    @PostMapping({"/productions", "/pages/{pageId}/productions"})
    public ResponseEntity<ProductionResponse> create(
            @PathVariable(required = false) String pageId,
            @RequestBody ProductionRequest body,
            HttpServletRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(service.create(currentUser(request), pageId, body));
    }

    @GetMapping({"/productions/{id}", "/pages/{pageId}/productions/{id}"})
    public ProductionResponse get(
            @PathVariable(required = false) String pageId,
            @PathVariable String id,
            HttpServletRequest request
    ) {
        return service.get(currentUser(request), pageId, id);
    }

    @PutMapping({"/productions/{id}", "/pages/{pageId}/productions/{id}"})
    public ProductionResponse update(
            @PathVariable(required = false) String pageId,
            @PathVariable String id,
            @RequestBody ProductionRequest body,
            HttpServletRequest request
    ) {
        return service.update(currentUser(request), pageId, id, body);
    }

    @PutMapping({"/productions/{id}/brief", "/pages/{pageId}/productions/{id}/brief"})
    public ProductionResponse updateBrief(
            @PathVariable(required = false) String pageId,
            @PathVariable String id,
            @RequestBody ProductionBriefService.BriefRequest body,
            HttpServletRequest request
    ) {
        return briefs.update(currentUser(request), pageId, id, body);
    }

    @DeleteMapping({"/productions/{id}", "/pages/{pageId}/productions/{id}"})
    public ResponseEntity<Void> delete(
            @PathVariable(required = false) String pageId,
            @PathVariable String id,
            @org.springframework.web.bind.annotation.RequestParam(defaultValue = "move") String assets,
            HttpServletRequest request
    ) {
        service.delete(currentUser(request), pageId, id, "delete".equals(assets));
        return ResponseEntity.noContent().build();
    }

    @GetMapping({"/productions/{id}/items", "/pages/{pageId}/productions/{id}/items"})
    public java.util.List<ProductionItemResponse> listItems(
            @PathVariable(required = false) String pageId,
            @PathVariable String id,
            HttpServletRequest request
    ) {
        return service.listItems(currentUser(request), pageId, id);
    }

    @PostMapping({"/productions/{id}/items", "/pages/{pageId}/productions/{id}/items"})
    public ResponseEntity<ProductionItemResponse> addItem(
            @PathVariable(required = false) String pageId,
            @PathVariable String id,
            @RequestBody Map<String, String> body,
            HttpServletRequest request
    ) {
        ProductionItemResponse added = service.addItem(
                currentUser(request), pageId, id, body.get("generationId"));
        return ResponseEntity.status(HttpStatus.CREATED).body(added);
    }

    @DeleteMapping({"/productions/{id}/items/{generationId}", "/pages/{pageId}/productions/{id}/items/{generationId}"})
    public ResponseEntity<Void> removeItem(
            @PathVariable(required = false) String pageId,
            @PathVariable String id,
            @PathVariable String generationId,
            HttpServletRequest request
    ) {
        service.removeItem(currentUser(request), pageId, id, generationId);
        return ResponseEntity.noContent().build();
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
