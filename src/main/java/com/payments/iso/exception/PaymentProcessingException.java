package com.payments.iso.exception;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** General payment processing failure. */
@ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
public class PaymentProcessingException extends RuntimeException {
    public PaymentProcessingException(String message) { super(message); }
    public PaymentProcessingException(String message, Throwable cause) { super(message, cause); }
}
