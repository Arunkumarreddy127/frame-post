package com.example.framepost.asset;

import java.util.List;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.example.framepost.format.SessionUsers;

@RestController
@RequestMapping("/api/pages/{pageId}/assets")
public class AssetController {

    public record ReferenceRequest(String generationId, String outputKey) {
    }

    public record ImageRequest(String model, String prompt) {
    }

    private final AssetService service;
    private final SessionUsers users;

    public AssetController(AssetService service, SessionUsers users) {
        this.service = service;
        this.users = users;
    }

    @GetMapping
    public List<AssetService.AssetResponse> list(@PathVariable String pageId, HttpServletRequest request) {
        return service.list(users.require(request), pageId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public AssetService.AssetResponse create(@PathVariable String pageId,
            @RequestBody AssetService.AssetRequest body, HttpServletRequest request) {
        return service.create(users.require(request), pageId, body);
    }

    @PutMapping("/{assetId}")
    public AssetService.AssetResponse update(@PathVariable String pageId, @PathVariable String assetId,
            @RequestBody AssetService.AssetRequest body, HttpServletRequest request) {
        return service.update(users.require(request), pageId, assetId, body);
    }

    @DeleteMapping("/{assetId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable String pageId, @PathVariable String assetId, HttpServletRequest request) {
        service.delete(users.require(request), pageId, assetId);
    }

    @PostMapping("/{assetId}/references")
    public AssetService.AssetResponse addReference(@PathVariable String pageId, @PathVariable String assetId,
            @RequestBody ReferenceRequest body, HttpServletRequest request) {
        return service.addReference(users.require(request), pageId, assetId, body.generationId(), body.outputKey());
    }

    @PutMapping("/{assetId}/references/{referenceId}/primary")
    public AssetService.AssetResponse setPrimary(@PathVariable String pageId, @PathVariable String assetId,
            @PathVariable String referenceId, HttpServletRequest request) {
        return service.setPrimary(users.require(request), pageId, assetId, referenceId);
    }

    @DeleteMapping("/{assetId}/references/{referenceId}")
    public AssetService.AssetResponse removeReference(@PathVariable String pageId, @PathVariable String assetId,
            @PathVariable String referenceId, HttpServletRequest request) {
        return service.removeReference(users.require(request), pageId, assetId, referenceId);
    }

    @GetMapping("/{assetId}/image-plan")
    public AssetService.ImagePlan imagePlan(@PathVariable String pageId, @PathVariable String assetId,
            @RequestParam(required = false) String model, HttpServletRequest request) {
        return service.imagePlan(users.require(request), pageId, assetId, model);
    }

    @PostMapping("/{assetId}/images")
    public AssetService.AssetResponse generateImage(@PathVariable String pageId, @PathVariable String assetId,
            @RequestBody ImageRequest body, HttpServletRequest request) {
        return service.generateImage(users.require(request), pageId, assetId, body.model(), body.prompt());
    }
}
