package com.group7.evr.enums;

public enum PaymentType {
    RENTAL_CONTRACT("Rental Contract"),
    CHARGING_BOOKING("Charging Booking"),
    CHARGING_PREPAYMENT("Charging Prepayment"),
    CHARGING_DEPOSIT("Charging Deposit"),
    CHARGING_REFUND("Charging Refund"),
    CHARGING_DEDUCTION("Charging Deduction"),
    CHARGING_ADDITIONAL("Charging Additional"),
    DEPOSIT("Deposit");

    private final String value;

    PaymentType(String value) {
        this.value = value;
    }

    public String getValue() {
        return value;
    }

    public static PaymentType fromString(String input) {
        if (input == null || input.trim().isEmpty()) {
            throw new IllegalArgumentException("Payment type cannot be null or blank");
        }
        String normalized = input.trim();
        try {
            return PaymentType.valueOf(normalized.toUpperCase());
        } catch (IllegalArgumentException ex) {
            for (PaymentType type : values()) {
                if (type.value.equalsIgnoreCase(normalized)) {
                    return type;
                }
            }
            throw new IllegalArgumentException("Unsupported payment type: " + input, ex);
        }
    }
}
