package com.example.framepost.logging;

import java.io.IOException;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

@Component
public class RequestLoggingFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(RequestLoggingFilter.class);

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        long startNanos = System.nanoTime();
        String requestId = UUID.randomUUID().toString();
        String requestPath = request.getRequestURI();
        String query = safeQuery(request.getQueryString());
        if (!query.isBlank()) {
            requestPath += "?" + query;
        }

        MDC.put("requestId", requestId);
        log.info("Request started: requestId={}, method={}, path={}", requestId, request.getMethod(), requestPath);
        try {
            filterChain.doFilter(request, response);
        } catch (IOException | ServletException | RuntimeException exception) {
            log.error(
                    "Request failed: requestId={}, method={}, path={}, durationMs={}",
                    requestId,
                    request.getMethod(),
                    requestPath,
                    elapsedMillis(startNanos),
                    exception
            );
            throw exception;
        } finally {
            log.info(
                    "Request completed: requestId={}, method={}, path={}, status={}, durationMs={}",
                    requestId,
                    request.getMethod(),
                    requestPath,
                    response.getStatus(),
                    elapsedMillis(startNanos)
            );
            MDC.remove("requestId");
        }
    }

    private static String safeQuery(String query) {
        if (query == null || query.isBlank()) {
            return "";
        }
        StringBuilder safe = new StringBuilder();
        for (String parameter : query.split("&")) {
            int separator = parameter.indexOf('=');
            String name = separator < 0 ? parameter : parameter.substring(0, separator);
            if (safe.length() > 0) {
                safe.append('&');
            }
            safe.append(name).append("=[redacted]");
        }
        return safe.toString();
    }

    private static long elapsedMillis(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000;
    }
}
