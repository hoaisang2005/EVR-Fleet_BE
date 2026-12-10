package com.group7.evr.enums;

public enum ConnectorType {
    TYPE_2("Type 2"),
    CCS2("CCS2"),
    CHADEMO("CHAdeMO"),
    GB_T("GB/T");

    private final String value;

    ConnectorType(String value) {
        this.value = value;
    }

    public String getValue() {
        return value;
    }

    public static ConnectorType fromString(String input) {
        if (input == null || input.trim().isEmpty()) {
            throw new IllegalArgumentException("Connector type cannot be null or blank");
        }
        String normalized = input.trim();
        try {
            return ConnectorType.valueOf(normalized.toUpperCase().replace("-", "_").replace("/", "_"));
        } catch (IllegalArgumentException ex) {
            for (ConnectorType type : values()) {
                if (type.value.equalsIgnoreCase(normalized)) {
                    return type;
                }
            }
            throw new IllegalArgumentException("Unsupported connector type: " + input, ex);
        }
    }
}
