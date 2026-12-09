package com.example.framepost.admin;

import java.util.List;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.example.framepost.generation.GenerationDefinitionDocument;
import com.example.framepost.generation.GenerationDefinitionService;

@RestController
@RequestMapping("/api/admin/generation-definitions")
public class AdminGenerationDefinitionController {

    private final AdminAuthService auth;
    private final GenerationDefinitionService definitions;

    public AdminGenerationDefinitionController(
            AdminAuthService auth,
            GenerationDefinitionService definitions
    ) {
        this.auth = auth;
        this.definitions = definitions;
    }

    @GetMapping
    public List<GenerationDefinitionDocument> list(HttpServletRequest request) {
        requireAdmin(request);
        return definitions.all();
    }

    @GetMapping("/{key}")
    public GenerationDefinitionDocument get(
            @PathVariable String key,
            HttpServletRequest request
    ) {
        requireAdmin(request);
        return definitions.find(key).orElseThrow(() ->
                new org.springframework.web.server.ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Generation definition not found"));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public GenerationDefinitionDocument create(
            @RequestBody GenerationDefinitionDocument definition,
            HttpServletRequest request
    ) {
        AdminUser admin = requireAdmin(request);
        if (definitions.find(definition.key()).isPresent()) {
            throw new org.springframework.web.server.ResponseStatusException(
                    HttpStatus.CONFLICT, "Generation definition already exists");
        }
        return definitions.save(definition, admin.username());
    }

    @PutMapping("/{key}")
    public GenerationDefinitionDocument update(
            @PathVariable String key,
            @RequestBody GenerationDefinitionDocument definition,
            HttpServletRequest request
    ) {
        AdminUser admin = requireAdmin(request);
        GenerationDefinitionDocument existing = definitions.find(key).orElseThrow(() ->
                new org.springframework.web.server.ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Generation definition not found"));
        GenerationDefinitionDocument normalized = definition.withKey(key);
        return definitions.save(normalized.withAudit(
                existing.id(), existing.version(), existing.createdAt(), existing.updatedAt(),
                existing.createdBy(), admin.username()), admin.username());
    }

    @DeleteMapping("/{key}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable String key, HttpServletRequest request) {
        requireAdmin(request);
        GenerationDefinitionDocument definition = definitions.find(key).orElseThrow(() ->
                new org.springframework.web.server.ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Generation definition not found"));
        definitions.delete(definition);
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
