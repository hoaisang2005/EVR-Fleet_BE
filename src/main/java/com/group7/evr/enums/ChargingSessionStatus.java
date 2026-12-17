package com.group7.evr.enums;

public enum ChargingSessionStatus {
    NOT_STARTED("Not Started"),
    CHARGING("Charging"),
    COMPLETED("Completed"),
    INTERRUPTED("Interrupted"),
    PENDING_VERIFICATION("Pending Verification");

    private final String value;

    ChargingSessionStatus(String value) {
        this.value = value;
    }

    public String getValue() {
        return value;
    }

    public static ChargingSessionStatus fromString(String input) {
        if (input == null || input.trim().isEmpty()) {
            throw new IllegalArgumentException("Charging session status cannot be null or blank");
        }
        String normalized = input.trim();
        try {
            return ChargingSessionStatus.valueOf(normalized.toUpperCase().replace("-", "_").replace(" ", "_"));
        } catch (IllegalArgumentException ex) {
            for (ChargingSessionStatus s : values()) {
                if (s.value.equalsIgnoreCase(normalized)) return s;
            }
            throw new IllegalArgumentException("Unsupported charging session status: " + input, ex);
        }
    }
}
