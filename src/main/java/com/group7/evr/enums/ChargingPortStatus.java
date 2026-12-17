package com.group7.evr.enums;

public enum ChargingPortStatus {
    AVAILABLE("Available"),
    RESERVED("Reserved"),
    OCCUPIED("Occupied"),
    MAINTENANCE("Maintenance"),
    REPAIRING("Repairing"),
    SUSPENDED("Suspended"),
    OFFLINE("Offline");

    private final String value;

    ChargingPortStatus(String value) {
        this.value = value;
    }

    public String getValue() {
        return value;
    }

    public static ChargingPortStatus fromString(String input) {
        if (input == null || input.trim().isEmpty()) {
            throw new IllegalArgumentException("Charging port status cannot be null or blank");
        }
        String normalized = input.trim();
        try {
            return ChargingPortStatus.valueOf(normalized.toUpperCase());
        } catch (IllegalArgumentException ex) {
            for (ChargingPortStatus status : values()) {
                if (status.value.equalsIgnoreCase(normalized)) {
                    return status;
                }
            }
            throw new IllegalArgumentException("Unsupported charging port status: " + input, ex);
        }
    }
}
