package com.group7.evr.enums;

public enum FeedbackType {
    REVIEW("Review"),
    COMPLAINT("Complaint");

    private final String value;

    FeedbackType(String value) {
        this.value = value;
    }

    public String getValue() {
        return value;
    }

    public static FeedbackType fromString(String input) {
        if (input == null || input.trim().isEmpty()) {
            throw new IllegalArgumentException("Feedback type cannot be null or blank");
        }
        String normalized = input.trim();
        try {
            return FeedbackType.valueOf(normalized.toUpperCase());
        } catch (IllegalArgumentException ex) {
            for (FeedbackType type : values()) {
                if (type.value.equalsIgnoreCase(normalized)) {
                    return type;
                }
            }
            throw new IllegalArgumentException("Unsupported feedback type: " + input, ex);
        }
    }
}
