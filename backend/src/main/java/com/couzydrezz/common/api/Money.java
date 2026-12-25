package com.couzydrezz.common.api;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Decimal-string money formatting (Section 7.1). */
public final class Money {

    private Money() {}

    public static String format(BigDecimal value) {
        if (value == null) {
            return null;
        }
        return value.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}
