package com.convitec.order;

/** What the web layer receives after asking to register an order. */
public final class OrderResult {

    private final boolean accepted;
    private final Order order;
    private final String message;

    private OrderResult(boolean accepted, Order order, String message) {
        this.accepted = accepted;
        this.order = order;
        this.message = message;
    }

    static OrderResult accepted(Order order, String message) {
        return new OrderResult(true, order, message);
    }

    /** The order exists and is recorded as cancelled. */
    static OrderResult rejected(Order order, String message) {
        return new OrderResult(false, order, message);
    }

    /** The request was malformed, so no order was created. */
    public static OrderResult invalid(String message) {
        return new OrderResult(false, null, message);
    }

    public boolean isAccepted() {
        return accepted;
    }

    /** The recorded order, or null if the request was invalid. */
    public Order getOrder() {
        return order;
    }

    /** Text for the user: the acceptance or the reason for the rejection. */
    public String getMessage() {
        return message;
    }
}
