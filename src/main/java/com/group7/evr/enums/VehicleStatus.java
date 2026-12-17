package com.group7.evr.enums;

public enum VehicleStatus {
    AVAILABLE("Available"),
    RENTED("Rented"),
    PENDING_INSPECTION("PendingInspection"),
    CLEANING("Cleaning"),
    TEMPORARILY_UNAVAILABLE("TemporarilyUnavailable"),
    MAINTENANCE("Maintenance"),
    REPAIRING("Repairing"),
    OUT_OF_SERVICE("OutOfService");

    private final String value;

    VehicleStatus(String value) {
        this.value = value;
    }

    public String getValue() {
        return value;
    }

    public boolean isBlockedFromBooking() {
        return this == MAINTENANCE
                || this == REPAIRING
                || this == TEMPORARILY_UNAVAILABLE
                || this == OUT_OF_SERVICE;
    }

    @Override
    public String toString() {
        return value;
    }
}
