package com.convitec.order;

/**
 * Saves an order. {@link OrderService} calls it after every change, always
 * before acting on the decision just recorded (sending a request, a
 * confirmation or a release), so a restart can pick up where it stopped.
 * It may be called from several threads. If it throws, the operation stops.
 */
public interface OrderStore {

    void save(Order order);
    default Order[] load() { return new Order[0]; }
}
