package com.dalai.llama.preprod.invitation.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;

/** The only exception the invitation package throws on purpose; mapped by {@link InvitationExceptionHandler}. */
@Getter
public class InvitationException extends RuntimeException {

    private final HttpStatus status;
    private final String code;

    public InvitationException(HttpStatus status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public static InvitationException notFound(String what) {
        return new InvitationException(HttpStatus.NOT_FOUND, "NOT_FOUND", what + " not found");
    }

    public static InvitationException badRequest(String code, String message) {
        return new InvitationException(HttpStatus.BAD_REQUEST, code, message);
    }

    public static InvitationException unauthorized(String message) {
        return new InvitationException(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", message);
    }

    public static InvitationException conflict(String code, String message) {
        return new InvitationException(HttpStatus.CONFLICT, code, message);
    }

    public static InvitationException paymentRequired(String message) {
        return new InvitationException(HttpStatus.PAYMENT_REQUIRED, "INSUFFICIENT_BALANCE", message);
    }

    public static InvitationException gone(String message) {
        return new InvitationException(HttpStatus.GONE, "ENDED", message);
    }

    public static InvitationException tooMany(String message) {
        return new InvitationException(HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED", message);
    }

    public static InvitationException upstream(String message) {
        return new InvitationException(HttpStatus.BAD_GATEWAY, "UPSTREAM", message);
    }
}
