package com.group7.evr.enums;

public enum PaymentStatus {
    PENDING("Pending"),
    SUCCESS("Success"),
    FAILED("Failed"),
    HELD("Held"),
    PARTIALLY_REFUNDED("Partially Refunded"),
    REFUNDED("Refunded"),
    PARTIALLY_DEDUCTED("Partially Deducted"),
    FULLY_DEDUCTED("Fully Deducted"),
    FORFEITED("Forfeited");

    private final String value;

    PaymentStatus(String value) {
        this.value = value;
    }

    public String getValue() {
        return value;
    }

    @Override
    public String toString() {
        return value;
    }
}
