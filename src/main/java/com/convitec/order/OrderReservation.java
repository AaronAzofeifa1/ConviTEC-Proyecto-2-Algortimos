package com.convitec.order;

/**
 * Units of one product that one branch (possibly the local one) sets aside
 * for an order. The id is the one sent in the messages to that branch.
 */
public final class OrderReservation {

    private final String reservationId;
    private final String branchCode;
    private final String productCode;
    private final int quantity;
    private ReservationStatus status = ReservationStatus.REQUESTED;
    private String reason;

    OrderReservation(String reservationId, String branchCode, String productCode, int quantity) {
        this.reservationId = reservationId;
        this.branchCode = branchCode;
        this.productCode = productCode;
        this.quantity = quantity;
    }

    public String getReservationId() {
        return reservationId;
    }

    public String getBranchCode() {
        return branchCode;
    }

    public String getProductCode() {
        return productCode;
    }

    public int getQuantity() {
        return quantity;
    }

    public synchronized ReservationStatus getStatus() {
        return status;
    }

    /** Why the branch refused or did not answer, if it said so. */
    public synchronized String getReason() {
        return reason;
    }

    synchronized void setStatus(ReservationStatus status, String reason) {
        this.status = status;
        this.reason = reason;
    }
}
