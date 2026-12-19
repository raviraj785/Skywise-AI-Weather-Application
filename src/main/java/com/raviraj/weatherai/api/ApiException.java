package com.raviraj.weatherai.api;

import org.springframework.http.HttpStatus;

/** Only safe, user-facing messages belong here. Never include a provider URL or key. */
public class ApiException extends RuntimeException {
    private static final long serialVersionUID = 1L;
    private final HttpStatus status;

    public ApiException(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }

    public HttpStatus status() {
        return status;
    }
}
