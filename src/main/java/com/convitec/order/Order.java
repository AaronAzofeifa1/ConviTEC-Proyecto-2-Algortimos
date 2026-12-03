package com.convitec.order;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * An order registered in this branch: what was requested, where it goes and
 * which branches set units aside for it. Only {@link OrderService} changes it.
 */
public final class Order {

    private final String id;
    private final long sequence;
    private final String branchCode;
    private final Instant createdAt;
    private final String destination;
    private final OrderLine[] lines;
    private final OrderReservation[] reservations;
    private OrderStatus status = OrderStatus.VERIFYING;
    private String cancelReason;
    private Instant deliveredAt;
    private int travelMinutes;
    private String requestId;
    private String[] requestedCodes;
    private int[] requestedQuantities;
    void rememberRequest(String key, String[] codes, int[] quantities) {
        requestId = key;
        if (key != null) {
            requestedCodes = codes.clone();
            requestedQuantities = quantities.clone();
        }
    }
    boolean sameRequest(String[] codes, int[] quantities, String dest) {
        return dest != null && destination.equals(dest.trim()) && java.util.Arrays.equals(codes, requestedCodes)
                && java.util.Arrays.equals(quantities, requestedQuantities);
    }
    public Instant getDeliveredAt() { return deliveredAt; }
    public int getTravelMinutes() { return travelMinutes; }
    public String getRequestId() { return requestId; }

    Order(String id, long sequence, String branchCode, Instant createdAt, String destination,
          OrderLine[] lines, OrderReservation[] reservations) {
        this.id = id;
        this.sequence = sequence;
        this.branchCode = branchCode;
        this.createdAt = createdAt;
        this.destination = destination;
        this.lines = lines.clone();
        this.reservations = reservations.clone();
    }

    public String getId() {
        return id;
    }

    /** Number that orders the orders of the branch by creation. */
    public long getSequence() {
        return sequence;
    }

    public String getBranchCode() {
        return branchCode;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public String getDestination() {
        return destination;
    }

    public OrderLine[] getLines() {
        return lines.clone();
    }

    public OrderReservation[] getReservations() {
        return reservations.clone();
    }

    public synchronized OrderStatus getStatus() {
        return status;
    }

    public synchronized String getCancelReason() {
        return cancelReason;
    }

    public BigDecimal getTotal() {
        BigDecimal total = BigDecimal.ZERO;
        for (OrderLine line : lines) {
            total = total.add(line.getSubtotal());
        }
        return total;
    }

    /** Codes of the branches that took part in the order, without repeats. */
    public String[] getParticipatingBranches() {
        String[] found = new String[reservations.length];
        int count = 0;
        for (OrderReservation reservation : reservations) {
            boolean repeated = false;
            for (int i = 0; i < count; i++) {
                if (found[i].equals(reservation.getBranchCode())) {
                    repeated = true;
                }
            }
            if (!repeated) {
                found[count++] = reservation.getBranchCode();
            }
        }
        String[] result = new String[count];
        System.arraycopy(found, 0, result, 0, count);
        return result;
    }

    synchronized void markPendingDelivery() {
        requireStatus(OrderStatus.VERIFYING);
        status = OrderStatus.PENDING_DELIVERY;
    }

    synchronized void cancel(String reason) {
        requireStatus(OrderStatus.VERIFYING);
        status = OrderStatus.CANCELLED;
        cancelReason = reason;
    }

    synchronized void markDelivered(Instant at, int minutes) {
        requireStatus(OrderStatus.PENDING_DELIVERY);
        for (OrderReservation reservation : reservations) {
            if (reservation.getStatus() != ReservationStatus.CONFIRMED) {
                throw new IllegalStateException("Order " + id + " still has unconfirmed units");
            }
        }
        deliveredAt = at;
        travelMinutes = minutes;
        status = OrderStatus.DELIVERED;
    }

    private void requireStatus(OrderStatus expected) {
        if (status != expected) {
            throw new IllegalStateException("Order " + id + " is " + status + ", expected " + expected);
        }
    }

    @Override
    public synchronized String toString() {
        return id + " -> " + destination + " [" + status + "]";
    }
}
