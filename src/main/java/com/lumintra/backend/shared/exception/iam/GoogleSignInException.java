package com.lumintra.backend.shared.exception.iam;

import org.springframework.http.HttpStatus;

/** Expected failures of Google sign-in and account linking, each with a stable error code. */
public class GoogleSignInException extends RuntimeException {

    public enum Reason {
        INVALID_TOKEN("GOOGLE_INVALID_TOKEN", HttpStatus.BAD_REQUEST, "Failed to verify Google token."),
        EMAIL_NOT_VERIFIED("GOOGLE_EMAIL_NOT_VERIFIED", HttpStatus.FORBIDDEN, "Google has not verified this email address."),
        UNAVAILABLE("GOOGLE_UNAVAILABLE", HttpStatus.SERVICE_UNAVAILABLE, "Google sign-in is temporarily unavailable."),
        LOGIN_DISABLED("GOOGLE_LOGIN_DISABLED", HttpStatus.FORBIDDEN, "Google sign-in is turned off for this account."),
        ACCOUNT_MISMATCH("GOOGLE_ACCOUNT_MISMATCH", HttpStatus.CONFLICT, "This account is linked to a different Google account."),
        EMAIL_MISMATCH("GOOGLE_EMAIL_MISMATCH", HttpStatus.BAD_REQUEST, "The Google account email does not match this account."),
        ALREADY_LINKED("GOOGLE_ALREADY_LINKED", HttpStatus.CONFLICT, "This Google account is linked to another account."),
        CUSTOMERS_ONLY("GOOGLE_CUSTOMERS_ONLY", HttpStatus.FORBIDDEN, "Google sign-in is not supported for staff accounts."),
        PASSWORD_REQUIRED("PASSWORD_REQUIRED", HttpStatus.CONFLICT, "Set a password before unlinking Google.");

        private final String code;
        private final HttpStatus status;
        private final String message;

        Reason(String code, HttpStatus status, String message) {
            this.code = code;
            this.status = status;
            this.message = message;
        }
    }

    private final Reason reason;

    public GoogleSignInException(Reason reason) {
        super(reason.message);
        this.reason = reason;
    }

    public GoogleSignInException(Reason reason, Throwable cause) {
        super(reason.message, cause);
        this.reason = reason;
    }

    public Reason getReason() {
        return reason;
    }

    public String getCode() {
        return reason.code;
    }

    public HttpStatus getStatus() {
        return reason.status;
    }
}
