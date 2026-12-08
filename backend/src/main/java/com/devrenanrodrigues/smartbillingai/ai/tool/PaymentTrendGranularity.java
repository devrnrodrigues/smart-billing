package com.devrenanrodrigues.smartbillingai.ai.tool;

public enum PaymentTrendGranularity {
    DAILY("day"),
    WEEKLY("week");

    private final String sqlUnit;

    PaymentTrendGranularity(String sqlUnit) {
        this.sqlUnit = sqlUnit;
    }

    public String sqlUnit() {
        return sqlUnit;
    }
}
