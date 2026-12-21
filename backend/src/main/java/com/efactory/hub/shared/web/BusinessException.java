package com.efactory.hub.shared.web;

import org.springframework.http.HttpStatus;

/**
 * A rule violation reported to the client as RFC 9457 problem+json with a stable
 * {@code code}, for example {@code KYC_DOCUMENT_MISSING} or {@code AGREEMENTS_NOT_SIGNED}.
 */
public class BusinessException extends RuntimeException {

    private final String code;
    private final HttpStatus status;

    public BusinessException(String code, HttpStatus status, String message) {
        super(message);
        this.code = code;
        this.status = status;
    }

    public String getCode() {
        return code;
    }

    public HttpStatus getStatus() {
        return status;
    }
}
