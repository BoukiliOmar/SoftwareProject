package com.yallahnsafro.model;

/** What a price amount covers, so the budget can scale it correctly. */
public enum PricingUnit {
    /** Multiplied by the number of travelers (flight ticket, museum entry, meal). */
    PER_PERSON,
    /** Multiplied by the number of nights (hotel room). */
    PER_NIGHT,
    /** Paid once for the whole group (taxi, private tour). */
    PER_GROUP
}
