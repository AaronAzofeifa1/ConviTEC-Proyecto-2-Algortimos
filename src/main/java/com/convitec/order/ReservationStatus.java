package com.convitec.order;

/** State of the units one branch sets aside for one order. */
public enum ReservationStatus {
    /** Planned or requested, with no answer yet. The branch may or may not hold the units. */
    REQUESTED,
    RESERVED,
    /** The branch refused: it holds nothing for this order. */
    REJECTED,
    /** The units were taken out of the stock. */
    CONFIRMED,
    /** The units went back to the available stock. */
    RELEASED
}
