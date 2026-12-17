package com.group7.evr.enums;

public enum ChargingPaymentStatus {
    PENDING("Pending"),
    PAID("Paid"),
    PARTIALLY_REFUNDED("Partially Refunded"),
    REFUNDED("Refunded"),
    PARTIALLY_DEDUCTED("Partially Deducted"),
    FULLY_DEDUCTED("Fully Deducted"),
    FAILED("Failed");

    private final String value;

    ChargingPaymentStatus(String value) {
        this.value = value;
    }

    public String getValue() {
        return value;
    }

    public static ChargingPaymentStatus fromString(String input) {
        if (input == null || input.trim().isEmpty()) {
            throw new IllegalArgumentException("Charging payment status cannot be null or blank");
        }
        String normalized = input.trim();
        try {
            return ChargingPaymentStatus.valueOf(normalized.toUpperCase().replace("-", "_").replace(" ", "_"));
        } catch (IllegalArgumentException ex) {
            for (ChargingPaymentStatus s : values()) {
                if (s.value.equalsIgnoreCase(normalized)) return s;
            }
            throw new IllegalArgumentException("Unsupported charging payment status: " + input, ex);
        }
    }
}
