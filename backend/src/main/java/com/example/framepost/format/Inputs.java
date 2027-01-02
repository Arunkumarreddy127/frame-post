package com.example.framepost.format;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Validation shared by the creative direction services. */
public final class Inputs {

    private Inputs() {
    }

    public static ResponseStatusException invalid(String reason) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, reason);
    }

    public static ResponseStatusException conflict(String reason) {
        return new ResponseStatusException(HttpStatus.CONFLICT, reason);
    }

    /** Trimmed text that may be empty. */
    public static String text(String value, String field, int maxLength) {
        String trimmed = value == null ? "" : value.trim();
        if (trimmed.length() > maxLength) {
            throw invalid(field + " must be at most " + maxLength + " characters");
        }
        return trimmed;
    }

    public static String required(String value, String field, int maxLength) {
        String trimmed = text(value, field, maxLength);
        if (trimmed.isEmpty()) {
            throw invalid(field + " is required");
        }
        return trimmed;
    }

    /** Cuts model output to size instead of rejecting it. */
    public static String clip(String value, int maxLength) {
        String trimmed = value == null ? "" : value.trim();
        return trimmed.length() <= maxLength ? trimmed : trimmed.substring(0, maxLength);
    }
}
