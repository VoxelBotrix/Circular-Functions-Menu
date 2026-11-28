package dev.voxelbotrix.cfm.api;

import java.util.Objects;

public record CfmActionResult(Status status, String errorCode, String message) {
    private static final CfmActionResult OK = new CfmActionResult(Status.SUCCESS, "", "");

    public CfmActionResult {
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(errorCode, "errorCode");
        Objects.requireNonNull(message, "message");
    }

    public static CfmActionResult success() {
        return OK;
    }

    public static CfmActionResult unavailable(String errorCode, String message) {
        return new CfmActionResult(Status.UNAVAILABLE, requireCode(errorCode), message == null ? "" : message);
    }

    public static CfmActionResult failure(String errorCode, String message) {
        return new CfmActionResult(Status.FAILURE, requireCode(errorCode), message == null ? "" : message);
    }

    private static String requireCode(String code) {
        if (code == null || code.isBlank()) {
            throw new IllegalArgumentException("errorCode must not be blank");
        }
        return code;
    }

    public enum Status {
        SUCCESS,
        UNAVAILABLE,
        FAILURE
    }
}
