package com.example.framepost.format;

import java.util.List;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** The direction card and the format of a page, plus the dropdown options used to set them. */
@RestController
@RequestMapping("/api")
public class DirectionController {

    public record LockRequest(Long lockVersion) {
    }

    private final DirectionService directions;
    private final FormatService formats;
    private final StyleOptions options;
    private final SessionUsers users;

    public DirectionController(DirectionService directions, FormatService formats, StyleOptions options,
            SessionUsers users) {
        this.directions = directions;
        this.formats = formats;
        this.options = options;
        this.users = users;
    }

    @GetMapping("/style-options")
    public StyleOptions.Catalog styleOptions(HttpServletRequest request) {
        users.require(request);
        return options.catalog();
    }

    @GetMapping("/pages/{pageId}/direction")
    public StyleBible direction(@PathVariable String pageId, HttpServletRequest request) {
        return directions.get(users.require(request), pageId);
    }

    @PutMapping("/pages/{pageId}/direction")
    public StyleBible saveDirection(@PathVariable String pageId, @RequestBody DirectionService.CardRequest body,
            HttpServletRequest request) {
        return directions.save(users.require(request), pageId, body);
    }

    @PostMapping(value = "/pages/{pageId}/direction/draft", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public StyleBible draft(@PathVariable String pageId,
            @RequestParam(required = false) String description,
            @RequestParam(required = false) String field,
            @RequestPart(value = "screenshots", required = false) List<MultipartFile> screenshots,
            HttpServletRequest request) {
        return directions.draft(users.require(request), pageId, description, screenshots, field);
    }

    @PostMapping("/pages/{pageId}/direction/feedback")
    public DirectionService.Proposal feedback(@PathVariable String pageId,
            @RequestBody DirectionService.FeedbackRequest body, HttpServletRequest request) {
        return directions.feedback(users.require(request), pageId, body);
    }

    @GetMapping("/pages/{pageId}/format")
    public Format format(@PathVariable String pageId, HttpServletRequest request) {
        return formats.get(users.require(request), pageId);
    }

    @PutMapping("/pages/{pageId}/format")
    public Format saveFormat(@PathVariable String pageId, @RequestBody FormatService.FormatRequest body,
            HttpServletRequest request) {
        return formats.save(users.require(request), pageId, body);
    }

    @PostMapping("/pages/{pageId}/format/lock")
    public Format lock(@PathVariable String pageId, @RequestBody LockRequest body, HttpServletRequest request) {
        return formats.lock(users.require(request), pageId, body.lockVersion());
    }
}
