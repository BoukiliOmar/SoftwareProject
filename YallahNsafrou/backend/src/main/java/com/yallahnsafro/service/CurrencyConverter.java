package com.yallahnsafro.service;

import java.math.BigDecimal;

public interface CurrencyConverter {
    /** @throws IllegalArgumentException if a currency is not supported */
    BigDecimal convert(BigDecimal amount, String from, String to);
    boolean supports(String currency);
}
