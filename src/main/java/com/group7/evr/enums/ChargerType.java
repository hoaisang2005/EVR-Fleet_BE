package com.group7.evr.enums;

public enum ChargerType {
    AC_STANDARD("AC Standard (11kW)"),
    DC_FAST("DC Fast (60kW)"),
    DC_ULTRA_FAST("DC Ultra Fast (150kW+)");

    private final String value;

    ChargerType(String value) {
        this.value = value;
    }

    public String getValue() {
        return value;
    }

    public static ChargerType fromString(String input) {
        if (input == null || input.trim().isEmpty()) {
            throw new IllegalArgumentException("Charger type cannot be null or blank");
        }
        String normalized = input.trim();
        try {
            return ChargerType.valueOf(normalized.toUpperCase());
        } catch (IllegalArgumentException ex) {
            for (ChargerType type : values()) {
                if (type.value.equalsIgnoreCase(normalized)) {
                    return type;
                }
            }
            throw new IllegalArgumentException("Unsupported charger type: " + input, ex);
        }
    }
}
