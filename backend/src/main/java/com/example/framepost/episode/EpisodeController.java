package com.example.framepost.episode;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.example.framepost.format.SessionUsers;

@RestController
@RequestMapping("/api/pages/{pageId}/productions")
public class EpisodeController {

    public record VersionRequest(Long version) {
    }

    private final EpisodeService service;
    private final SessionUsers users;

    public EpisodeController(EpisodeService service, SessionUsers users) {
        this.service = service;
        this.users = users;
    }

    @PostMapping("/from-format")
    @ResponseStatus(HttpStatus.CREATED)
    public EpisodeService.Episode create(@PathVariable String pageId,
            @RequestBody EpisodeService.FromFormatRequest body, HttpServletRequest request) {
        return service.create(users.require(request), pageId, body);
    }

    @GetMapping("/{id}/shot-list")
    public EpisodeService.Episode get(@PathVariable String pageId, @PathVariable String id,
            HttpServletRequest request) {
        return service.get(users.require(request), pageId, id);
    }

    @PostMapping("/{id}/shot-list")
    public EpisodeService.Episode draft(@PathVariable String pageId, @PathVariable String id,
            @RequestBody VersionRequest body, HttpServletRequest request) {
        return service.draftShotList(users.require(request), pageId, id, body.version());
    }

    @PutMapping("/{id}/shot-list")
    public EpisodeService.Episode save(@PathVariable String pageId, @PathVariable String id,
            @RequestBody EpisodeService.ShotListRequest body, HttpServletRequest request) {
        return service.saveShotList(users.require(request), pageId, id, body);
    }

    @GetMapping("/{id}/clip-plan")
    public EpisodeService.Plan plan(@PathVariable String pageId, @PathVariable String id,
            HttpServletRequest request) {
        return service.plan(users.require(request), pageId, id);
    }

    @PostMapping("/{id}/clips/{order}/generate")
    public EpisodeService.Episode generateClip(@PathVariable String pageId, @PathVariable String id,
            @PathVariable int order, @RequestBody EpisodeService.GenerateRequest body, HttpServletRequest request) {
        return service.generateClip(users.require(request), pageId, id, order, body);
    }

    @PostMapping("/{id}/clips/{order}/frame")
    public EpisodeService.Episode generateFrame(@PathVariable String pageId, @PathVariable String id,
            @PathVariable int order, @RequestBody EpisodeService.GenerateRequest body, HttpServletRequest request) {
        return service.generateFrame(users.require(request), pageId, id, order, body);
    }

    @PutMapping("/{id}/clips/{order}/frame")
    public EpisodeService.Episode setFrame(@PathVariable String pageId, @PathVariable String id,
            @PathVariable int order, @RequestBody EpisodeService.FrameRequest body, HttpServletRequest request) {
        return service.setFrame(users.require(request), pageId, id, order, body);
    }
}
