package com.dropzone.common;

public final class DomainFailure extends IllegalStateException {
    public enum Reason { SESSION, MISSING, EXPIRED, FULL, FORBIDDEN, UNAVAILABLE }

    private final Reason reason;

    public DomainFailure(Reason reason) {
        super(reason == Reason.FULL ? "Room full" : reason.name());
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}
