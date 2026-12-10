package com.example.framepost.logging;

import java.io.IOException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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
        String requestPath = request.getRequestURI();
        String query = request.getQueryString();
        if (query != null && !query.isBlank()) {
            requestPath += "?" + query;
        }

        log.info("Request started: method={}, path={}", request.getMethod(), requestPath);
        try {
            filterChain.doFilter(request, response);
        } catch (IOException | ServletException | RuntimeException exception) {
            log.error(
                    "Request failed: method={}, path={}, durationMs={}",
                    request.getMethod(),
                    requestPath,
                    elapsedMillis(startNanos),
                    exception
            );
            throw exception;
        } finally {
            log.info(
                    "Request completed: method={}, path={}, status={}, durationMs={}",
                    request.getMethod(),
                    requestPath,
                    response.getStatus(),
                    elapsedMillis(startNanos)
            );
        }
    }

    private static long elapsedMillis(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000;
    }
}
