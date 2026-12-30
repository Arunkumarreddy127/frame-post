package com.example.framepost.admin;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.example.framepost.cost.CostCatalogService;
import com.example.framepost.cost.CostCatalogService.CatalogView;
import com.example.framepost.cost.CostCatalogService.EntryView;
import com.example.framepost.cost.CostCatalogService.SaveRequest;
import com.example.framepost.cost.PriceSyncService;
import com.example.framepost.cost.PriceSyncService.ApplyRequest;
import com.example.framepost.cost.PriceSyncService.ApplyResult;
import com.example.framepost.cost.PriceSyncService.Preview;

@RestController
@RequestMapping("/api/admin/cost-catalog")
public class AdminCostCatalogController {

    private final AdminAuthService auth;
    private final CostCatalogService costCatalog;
    private final PriceSyncService priceSync;

    public AdminCostCatalogController(
            AdminAuthService auth, CostCatalogService costCatalog, PriceSyncService priceSync
    ) {
        this.auth = auth;
        this.costCatalog = costCatalog;
        this.priceSync = priceSync;
    }

    @GetMapping("/catalogs")
    public List<CatalogView> catalogs(HttpServletRequest request) {
        requireAdmin(request);
        return costCatalog.catalogs();
    }

    @GetMapping("/catalogs/{key}/entries")
    public List<EntryView> entries(@PathVariable String key, HttpServletRequest request) {
        requireAdmin(request);
        return costCatalog.entries(key);
    }

    @PutMapping("/catalogs/{key}/entries")
    public List<EntryView> save(
            @PathVariable String key,
            @RequestBody SaveRequest body,
            HttpServletRequest request
    ) {
        AdminUser admin = requireAdmin(request);
        return costCatalog.save(key, body, admin.username());
    }

    @GetMapping("/catalogs/{key}/observed")
    public Preview observed(
            @PathVariable String key,
            @RequestParam(required = false) Integer days,
            HttpServletRequest request
    ) {
        requireAdmin(request);
        return priceSync.preview(key, days);
    }

    @PostMapping("/catalogs/{key}/sync")
    public ApplyResult sync(
            @PathVariable String key,
            @RequestBody ApplyRequest body,
            HttpServletRequest request
    ) {
        AdminUser admin = requireAdmin(request);
        return priceSync.apply(key, body, admin.username());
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
