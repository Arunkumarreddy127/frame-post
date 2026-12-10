package com.example.framepost.admin;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.example.framepost.cost.CostCatalogService;
import com.example.framepost.cost.CostCatalogService.CatalogView;
import com.example.framepost.cost.CostCatalogService.EntryView;
import com.example.framepost.cost.CostCatalogService.SaveRequest;

@RestController
@RequestMapping("/api/admin/cost-catalog")
public class AdminCostCatalogController {

    private final AdminAuthService auth;
    private final CostCatalogService costCatalog;

    public AdminCostCatalogController(AdminAuthService auth, CostCatalogService costCatalog) {
        this.auth = auth;
        this.costCatalog = costCatalog;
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
