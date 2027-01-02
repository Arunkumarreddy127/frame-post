package com.example.framepost.asset;

import java.util.List;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.example.framepost.format.SessionUsers;

@RestController
@RequestMapping("/api/pages/{pageId}/asset-requirements")
public class AssetRequirementController {

    public record RequirementResponse(String id, String assetId, Asset.Type type, String role, String variantId,
            String notes, boolean excluded, AssetRequirement.Status status, boolean inherited) {
    }

    private final AssetLinkService links;
    private final SessionUsers users;

    public AssetRequirementController(AssetLinkService links, SessionUsers users) {
        this.links = links;
        this.users = users;
    }

    @GetMapping
    public List<RequirementResponse> list(@PathVariable String pageId,
            @RequestParam(required = false) String productionId, HttpServletRequest request) {
        return links.effective(users.require(request), pageId, productionId).stream()
                .map(linked -> new RequirementResponse(linked.requirement().id(), linked.requirement().assetId(),
                        linked.requirement().type(), linked.requirement().role(), linked.requirement().variantId(),
                        linked.requirement().notes(), linked.requirement().excluded(), linked.status(),
                        linked.inherited()))
                .toList();
    }

    @PutMapping
    public List<RequirementResponse> link(@PathVariable String pageId,
            @RequestParam(required = false) String productionId,
            @RequestBody AssetLinkService.LinkRequest body, HttpServletRequest request) {
        links.link(users.require(request), pageId, productionId, body);
        return list(pageId, productionId, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unlink(@PathVariable String pageId, @PathVariable String id,
            @RequestParam(required = false) String productionId, HttpServletRequest request) {
        links.unlink(users.require(request), pageId, productionId, id);
    }
}
