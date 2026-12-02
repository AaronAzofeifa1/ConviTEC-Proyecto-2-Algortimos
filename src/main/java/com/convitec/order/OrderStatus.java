package com.convitec.order;

/** Life of an order. Only VERIFYING orders can be cancelled. */
public enum OrderStatus {
    /** Units are being reserved. No decision has been taken yet. */
    VERIFYING,
    /** Accepted: all units are reserved or confirmed and the order waits for its delivery. */
    PENDING_DELIVERY,
    DELIVERED,
    /** Rejected or cancelled. Every reservation must end released. */
    CANCELLED
}
