package com.example.framepost.config;

import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

@RestControllerAdvice
public class ApiExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<ProblemDetail> handleResponseStatusException(
            ResponseStatusException exception,
            HttpServletRequest request
    ) {
        HttpStatusCode status = exception.getStatusCode();
        log.warn(
                "API request rejected: requestId={}, method={}, path={}, status={}, reason={}",
                org.slf4j.MDC.get("requestId"),
                request.getMethod(),
                request.getRequestURI(),
                status.value(),
                exception.getClass().getSimpleName()
        );
        ProblemDetail detail = ProblemDetail.forStatusAndDetail(status, exception.getReason() == null
                ? "Request could not be completed"
                : exception.getReason());
        return ResponseEntity.status(status).body(detail);
    }
}
