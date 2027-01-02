package com.example.framepost.production;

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
public class ShotListController {

    public record VersionRequest(Long version) {
    }

    private final ShotListService service;
    private final SessionUsers users;

    public ShotListController(ShotListService service, SessionUsers users) {
        this.service = service;
        this.users = users;
    }

    @PostMapping("/from-format")
    @ResponseStatus(HttpStatus.CREATED)
    public ShotListService.ShotList create(@PathVariable String pageId,
            @RequestBody ShotListService.FromFormatRequest body, HttpServletRequest request) {
        return service.create(users.require(request), pageId, body);
    }

    @GetMapping("/{id}/shot-list")
    public ShotListService.ShotList get(@PathVariable String pageId, @PathVariable String id,
            HttpServletRequest request) {
        return service.get(users.require(request), pageId, id);
    }

    @PostMapping("/{id}/shot-list")
    public ShotListService.ShotList draft(@PathVariable String pageId, @PathVariable String id,
            @RequestBody VersionRequest body, HttpServletRequest request) {
        return service.draftShotList(users.require(request), pageId, id, body.version());
    }

    @PutMapping("/{id}/shot-list")
    public ShotListService.ShotList save(@PathVariable String pageId, @PathVariable String id,
            @RequestBody ShotListService.ShotListRequest body, HttpServletRequest request) {
        return service.saveShotList(users.require(request), pageId, id, body);
    }

    @GetMapping("/{id}/clip-plan")
    public ShotListService.Plan plan(@PathVariable String pageId, @PathVariable String id,
            HttpServletRequest request) {
        return service.plan(users.require(request), pageId, id);
    }

    @PostMapping("/{id}/clips/{order}/generate")
    public ShotListService.ShotList generateClip(@PathVariable String pageId, @PathVariable String id,
            @PathVariable int order, @RequestBody ShotListService.GenerateRequest body, HttpServletRequest request) {
        return service.generateClip(users.require(request), pageId, id, order, body);
    }

    @PostMapping("/{id}/clips/{order}/frame")
    public ShotListService.ShotList generateFrame(@PathVariable String pageId, @PathVariable String id,
            @PathVariable int order, @RequestBody ShotListService.GenerateRequest body, HttpServletRequest request) {
        return service.generateFrame(users.require(request), pageId, id, order, body);
    }

    @PutMapping("/{id}/clips/{order}/frame")
    public ShotListService.ShotList setFrame(@PathVariable String pageId, @PathVariable String id,
            @PathVariable int order, @RequestBody ShotListService.FrameRequest body, HttpServletRequest request) {
        return service.setFrame(users.require(request), pageId, id, order, body);
    }
}
