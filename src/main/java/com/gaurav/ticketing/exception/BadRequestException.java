package com.gaurav.ticketing.exception;

import org.springframework.http.HttpStatus;

public class BadRequestException extends DomainException {

    public BadRequestException(String errorCode, String message) {
        super(errorCode, HttpStatus.BAD_REQUEST, message);
    }

    public BadRequestException(String message) {
        this("BAD_REQUEST", message);
    }
}
