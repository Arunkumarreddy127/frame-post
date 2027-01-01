package com.example.framepost.admin;

import java.util.List;
import java.util.Map;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.example.framepost.agent.AgentLimitsService;
import com.example.framepost.agent.AgentLimitsService.LimitView;

@RestController
@RequestMapping("/api/admin/agent-limits")
public class AdminAgentLimitsController {

    private final AdminAuthService auth;
    private final AgentLimitsService limits;

    public AdminAgentLimitsController(AdminAuthService auth, AgentLimitsService limits) {
        this.auth = auth;
        this.limits = limits;
    }

    @GetMapping
    public List<LimitView> list(HttpServletRequest request) {
        requireAdmin(request);
        return limits.views();
    }

    /** Sets the named limits; a null value resets one to its default. */
    @PutMapping
    public List<LimitView> update(@RequestBody Map<String, Long> values, HttpServletRequest request) {
        AdminUser admin = requireAdmin(request);
        return limits.update(values, admin.username());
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
