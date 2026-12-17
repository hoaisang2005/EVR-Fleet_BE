package com.group7.evr.enums;

public enum BookingStatus {
    PENDING("Pending"),
    PENDING_PAYMENT("Pending Payment"),
    CONFIRMED("Confirmed"),
    CHECKED_IN("Checked-in"),
    CHARGING("Charging"),
    IN_PROGRESS("In Progress"),
    COMPLETED("Completed"),
    CANCELLED("Cancelled"),
    REJECTED("Rejected"),
    NO_SHOW("No-Show"),
    EXPIRED("Expired"),
    DENIED("Denied");

    private final String value;

    BookingStatus(String value) {
        this.value = value;
    }

    public String getValue() {
        return value;
    }

    @Override
    public String toString() {
        return value;
    }

    public static BookingStatus fromString(String input) {
        if (input == null || input.trim().isEmpty()) {
            throw new IllegalArgumentException("Booking status cannot be null or blank");
        }
        String normalized = input.trim();
        try {
            return BookingStatus.valueOf(normalized.toUpperCase().replace("-", "_").replace(" ", "_"));
        } catch (IllegalArgumentException ex) {
            for (BookingStatus status : values()) {
                if (status.value.equalsIgnoreCase(normalized)) {
                    return status;
                }
            }
            throw new IllegalArgumentException("Unsupported booking status: " + input, ex);
        }
    }
}
