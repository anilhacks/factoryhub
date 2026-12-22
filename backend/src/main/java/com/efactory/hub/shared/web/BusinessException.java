package com.efactory.hub.shared.web;

import org.springframework.http.HttpStatus;

import java.util.Map;

/**
 * A rule violation reported to the client as RFC 9457 problem+json with a stable
 * {@code code}, for example {@code KYC_DOCUMENT_MISSING} or {@code AGREEMENTS_NOT_SIGNED}.
 */
public class BusinessException extends RuntimeException {

    private final String code;
    private final HttpStatus status;
    private final Map<String, Object> properties;

    public BusinessException(String code, HttpStatus status, String message) {
        this(code, status, message, Map.of());
    }

    /** With extra problem members, for example {@code missing}: the items a gate found missing. */
    public BusinessException(String code, HttpStatus status, String message, Map<String, Object> properties) {
        super(message);
        this.code = code;
        this.status = status;
        this.properties = Map.copyOf(properties);
    }

    public Map<String, Object> getProperties() {
        return properties;
    }

    public String getCode() {
        return code;
    }

    public HttpStatus getStatus() {
        return status;
    }
}
