package com.convitec.order;

import com.convitec.model.Branch;
import com.convitec.model.Product;
import com.convitec.service.GlobalInventory;
import com.convitec.service.InventoryService;
import com.convitec.service.ProductNotFoundException;
import com.convitec.structures.AvlTree;
import java.time.Clock;
import java.util.function.Supplier;

/**
 * Registers and coordinates the orders of one branch.
 *
 * Registering an order follows these steps:
 * 1. Validate the request and check that a route to the destination exists.
 * 2. Decide how many units each branch supplies: the local branch first,
 *    then the remote branches with more stock first.
 * 3. Record the plan, then reserve: local units first, then one request per remote
 *    reservation. If any reservation fails, the order is cancelled and all the
 *    units already set aside, or possibly set aside, are released.
 * 4. If everything is reserved, record the decision to accept, and only then confirm
 *    every reservation.
 *
 * Confirmations and releases that get no answer stay pending and are retried by
 * {@link #resumeUnfinishedOrders()}, which also finishes what a restart interrupted.
 * Registrations are serialized: only one order is coordinated at a time.
 */
public final class OrderService {

    private static final class Plan {
        private final OrderReservation[] reservations;
        private final String shortage;

        private Plan(OrderReservation[] reservations, String shortage) {
            this.reservations = reservations;
            this.shortage = shortage;
        }
    }

    private final Branch localBranch;
    private final InventoryService inventory;
    private final GlobalInventory global;
    private final RouteChecker routes;
    private final SupplierGateway gateway;
    private final OrderStore store;
    private final Clock clock;

    private final AvlTree<Long, Order> orders = new AvlTree<>();
    private final Object flowLock = new Object();
    private long lastSequence;

    public OrderService(Branch localBranch, InventoryService inventory, GlobalInventory global,
                        RouteChecker routes, SupplierGateway gateway, OrderStore store) {
        this(localBranch, inventory, global, routes, gateway, store, Clock.systemUTC());
    }

    public OrderService(Branch localBranch, InventoryService inventory, GlobalInventory global,
                        RouteChecker routes, SupplierGateway gateway, OrderStore store, Clock clock) {
        if (localBranch == null || inventory == null || global == null || routes == null
                || gateway == null || store == null || clock == null) {
            throw new IllegalArgumentException("OrderService dependencies must not be null");
        }
        this.localBranch = localBranch;
        this.inventory = inventory;
        this.global = global;
        this.routes = routes;
        this.gateway = gateway;
        this.store = store;
        this.clock = clock;
    }

    /**
     * Registers an order and returns its outcome. A malformed request gives a
     * rejected result with no order. An order that cannot be completed (no route,
     * not enough units, a branch refusing) is recorded as cancelled and returned
     * with the reason.
     */
    public OrderResult registerOrder(String[] productCodes, int[] quantities, String destination) {
        OrderLine[] lines;
        try {
            lines = buildLines(productCodes, quantities);
            if (destination == null || destination.isBlank()) {
                throw new IllegalArgumentException("A delivery destination is required");
            }
        } catch (IllegalArgumentException e) {
            return OrderResult.invalid(e.getMessage());
        }
        String target = destination.trim();

        synchronized (flowLock) {
            long sequence = ++lastSequence;
            String orderId = localBranch.getCode() + "-" + sequence;

            if (!routes.routeExists(localBranch.getLocation(), target)) {
                return rejectWithoutReservations(orderId, sequence, lines, target,
                        "Destination unreachable: there is no route from "
                                + localBranch.getLocation() + " to " + target);
            }
            Plan plan = plan(orderId, lines);
            if (plan.shortage != null) {
                return rejectWithoutReservations(orderId, sequence, lines, target, plan.shortage);
            }

            Order order = newOrder(orderId, sequence, lines, target, plan.reservations);
            track(order);

            String failure = reserveAll(order);
            if (failure != null) {
                cancel(order, failure);
                return OrderResult.rejected(order, "Order cancelled: " + failure);
            }

            order.markPendingDelivery();
            store.save(order);
            int pending = confirmAll(order);
            String message = "Order " + orderId + " accepted";
            if (pending > 0) {
                message += "; " + pending + " confirmation(s) still pending and will be retried";
            }
            return OrderResult.accepted(order, message);
        }
    }

    /**
     * Finishes what is left undone, for example after a restart or a branch that
     * did not answer: orders with no decision are cancelled, cancelled orders get
     * their releases sent again, and accepted orders get their confirmations sent again.
     * Returns how many reservations are still waiting for an answer.
     */
    public int resumeUnfinishedOrders() {
        synchronized (flowLock) {
            int pending = 0;
            for (Order order : collect(null)) {
                switch (order.getStatus()) {
                    case VERIFYING:
                        pending += cancel(order, "Interrupted before it was completed");
                        break;
                    case CANCELLED:
                        pending += releaseAll(order);
                        break;
                    case PENDING_DELIVERY:
                        pending += confirmAll(order);
                        break;
                    default:
                        break;
                }
            }
            return pending;
        }
    }

    /** Marks an accepted order as delivered. All its units must be confirmed. */
    public void markDelivered(String orderId) {
        Order order = findOrder(orderId);
        if (order == null) {
            throw new IllegalArgumentException("Unknown order: " + orderId);
        }
        order.markDelivered();
        store.save(order);
    }

    /** Orders accepted and not yet delivered, oldest first. */
    public Order[] getPendingOrders() {
        return collect(OrderStatus.PENDING_DELIVERY);
    }

    /** Every order of this branch whatever its status, oldest first. */
    public Order[] getOrderHistory() {
        return collect(null);
    }

    /** The order with that id, or null if it does not exist. */
    public Order findOrder(String orderId) {
        if (orderId == null) {
            return null;
        }
        String id = orderId.trim();
        String prefix = localBranch.getCode() + "-";
        if (!id.startsWith(prefix)) {
            return null;
        }
        long sequence;
        try {
            sequence = Long.parseLong(id.substring(prefix.length()));
        } catch (NumberFormatException e) {
            return null;
        }
        Order order;
        synchronized (orders) {
            order = orders.find(sequence);
        }
        return order != null && order.getId().equals(id) ? order : null;
    }

    // ---- building the order --------------------------------------------------

    /** Validates the request and merges repeated products into one line. */
    private OrderLine[] buildLines(String[] codes, int[] quantities) {
        if (codes == null || quantities == null || codes.length == 0) {
            throw new IllegalArgumentException("An order needs at least one product");
        }
        if (codes.length != quantities.length) {
            throw new IllegalArgumentException("Every product needs a quantity");
        }
        String[] unique = new String[codes.length];
        int[] totals = new int[codes.length];
        int count = 0;
        for (int i = 0; i < codes.length; i++) {
            if (codes[i] == null || codes[i].isBlank()) {
                throw new IllegalArgumentException("A product code must not be empty");
            }
            String code = codes[i].trim();
            if (quantities[i] <= 0) {
                throw new IllegalArgumentException("The quantity of " + code + " must be greater than zero");
            }
            int position = -1;
            for (int j = 0; j < count; j++) {
                if (unique[j].equals(code)) {
                    position = j;
                }
            }
            if (position < 0) {
                unique[count] = code;
                totals[count++] = quantities[i];
            } else if (totals[position] > Integer.MAX_VALUE - quantities[i]) {
                throw new IllegalArgumentException("The quantity of " + code + " is too large");
            } else {
                totals[position] += quantities[i];
            }
        }
        OrderLine[] lines = new OrderLine[count];
        for (int i = 0; i < count; i++) {
            Product product = global.findProduct(unique[i]);
            if (product == null) {
                throw new IllegalArgumentException("Unknown product: " + unique[i]);
            }
            lines[i] = new OrderLine(product, totals[i]);
        }
        return lines;
    }

    /** Decides which branch supplies how many units, using the global copy of the stock. */
    private Plan plan(String orderId, OrderLine[] lines) {
        OrderReservation[] result = new OrderReservation[0];
        for (OrderLine line : lines) {
            String code = line.getProductCode();
            int remaining = line.getQuantity();
            int fromLocal = Math.min(remaining, inventory.getAvailableQuantity(code));
            if (fromLocal > 0) {
                result = append(result, newReservation(orderId, result.length,
                        localBranch.getCode(), code, fromLocal));
                remaining -= fromLocal;
            }
            GlobalInventory.BranchStock[] remote = global.findRemoteStock(code);
            for (int i = 0; i < remote.length && remaining > 0; i++) {
                int take = Math.min(remaining, remote[i].getAvailable());
                result = append(result, newReservation(orderId, result.length,
                        remote[i].getBranchCode(), code, take));
                remaining -= take;
            }
            if (remaining > 0) {
                return new Plan(null, "Not enough units of " + line.getProductName() + " (" + code
                        + ") in the chain: " + remaining + " missing");
            }
        }
        return new Plan(result, null);
    }

    private static OrderReservation newReservation(String orderId, int index, String branchCode,
                                                   String productCode, int quantity) {
        String id = String.format("RES-%s-%02d", orderId, index + 1);
        return new OrderReservation(id, branchCode, productCode, quantity);
    }

    private static OrderReservation[] append(OrderReservation[] source, OrderReservation extra) {
        OrderReservation[] result = new OrderReservation[source.length + 1];
        System.arraycopy(source, 0, result, 0, source.length);
        result[source.length] = extra;
        return result;
    }

    private Order newOrder(String id, long sequence, OrderLine[] lines, String destination,
                           OrderReservation[] reservations) {
        return new Order(id, sequence, localBranch.getCode(), clock.instant(),
                destination, lines, reservations);
    }

    private OrderResult rejectWithoutReservations(String id, long sequence, OrderLine[] lines,
                                                  String destination, String reason) {
        Order order = newOrder(id, sequence, lines, destination, new OrderReservation[0]);
        order.cancel(reason);
        track(order);
        return OrderResult.rejected(order, "Order cancelled: " + reason);
    }

    /** Adds the order to the history and saves it. */
    private void track(Order order) {
        synchronized (orders) {
            orders.insert(order.getSequence(), order);
        }
        store.save(order);
    }

    // ---- reserve, confirm, release -------------------------------------------

    /** Reserves local units first, then asks the other branches. Returns null, or why it failed. */
    private String reserveAll(Order order) {
        OrderReservation[] reservations = order.getReservations();
        for (OrderReservation reservation : reservations) {
            if (isLocal(reservation)) {
                String failure = reserveLocal(order, reservation);
                if (failure != null) {
                    return failure;
                }
            }
        }
        for (OrderReservation reservation : reservations) {
            if (!isLocal(reservation)) {
                String failure = reserveRemote(order, reservation);
                if (failure != null) {
                    return failure;
                }
            }
        }
        return null;
    }

    private String reserveLocal(Order order, OrderReservation reservation) {
        String failure = null;
        try {
            if (inventory.reserve(reservation.getProductCode(), reservation.getQuantity())) {
                reservation.setStatus(ReservationStatus.RESERVED, null);
            } else {
                failure = "Not enough units of " + reservation.getProductCode() + " in this branch";
                reservation.setStatus(ReservationStatus.REJECTED, failure);
            }
        } catch (ProductNotFoundException e) {
            failure = "Product " + reservation.getProductCode() + " is no longer in this branch";
            reservation.setStatus(ReservationStatus.REJECTED, failure);
        }
        store.save(order);
        return failure;
    }

    private String reserveRemote(Order order, OrderReservation reservation) {
        SupplierGateway.Reply reply = ask(() -> gateway.reserve(reservation.getBranchCode(),
                order.getId(), reservation.getReservationId(),
                reservation.getProductCode(), reservation.getQuantity()));
        String failure = null;
        switch (reply.getResult()) {
            case ACCEPTED:
                reservation.setStatus(ReservationStatus.RESERVED, null);
                break;
            case REJECTED:
                failure = "Branch " + reservation.getBranchCode() + " rejected the reservation of "
                        + reservation.getProductCode() + describe(reply);
                reservation.setStatus(ReservationStatus.REJECTED, reply.getReason());
                break;
            default:
                failure = "Branch " + reservation.getBranchCode()
                        + " did not respond to the reservation of " + reservation.getProductCode();
                reservation.setStatus(ReservationStatus.REQUESTED, reply.getReason());
                break;
        }
        store.save(order);
        return failure;
    }

    /** Records the cancellation, then releases. Returns how many releases are still pending. */
    private int cancel(Order order, String reason) {
        order.cancel(reason);
        store.save(order);
        return releaseAll(order);
    }

    /**
     * Releases every reservation that is, or may be, holding units. A branch that
     * says it holds nothing counts as released. Returns how many got no answer.
     */
    private int releaseAll(Order order) {
        int pending = 0;
        for (OrderReservation reservation : order.getReservations()) {
            ReservationStatus status = reservation.getStatus();
            if (status != ReservationStatus.RESERVED && status != ReservationStatus.REQUESTED) {
                continue;
            }
            if (isLocal(reservation)) {
                if (status == ReservationStatus.RESERVED) {
                    inventory.release(reservation.getProductCode(), reservation.getQuantity());
                }
                reservation.setStatus(ReservationStatus.RELEASED, null);
            } else {
                SupplierGateway.Reply reply = ask(() -> gateway.release(reservation.getBranchCode(),
                        order.getId(), reservation.getReservationId()));
                if (reply.getResult() == SupplierGateway.Result.NO_RESPONSE) {
                    pending++;
                    continue;
                }
                reservation.setStatus(ReservationStatus.RELEASED, reply.getReason());
            }
            store.save(order);
        }
        return pending;
    }

    /** Confirms every reserved unit. Returns how many confirmations are still pending. */
    private int confirmAll(Order order) {
        int pending = 0;
        for (OrderReservation reservation : order.getReservations()) {
            if (reservation.getStatus() != ReservationStatus.RESERVED) {
                continue;
            }
            if (isLocal(reservation)) {
                inventory.confirmReservation(reservation.getProductCode(), reservation.getQuantity());
                reservation.setStatus(ReservationStatus.CONFIRMED, null);
            } else {
                SupplierGateway.Reply reply = ask(() -> gateway.confirm(reservation.getBranchCode(),
                        order.getId(), reservation.getReservationId()));
                if (reply.getResult() != SupplierGateway.Result.ACCEPTED) {
                    // Kept as RESERVED and retried. A branch that keeps refusing needs manual review.
                    reservation.setStatus(ReservationStatus.RESERVED, reply.getReason());
                    pending++;
                    continue;
                }
                reservation.setStatus(ReservationStatus.CONFIRMED, null);
            }
            store.save(order);
        }
        return pending;
    }

    private boolean isLocal(OrderReservation reservation) {
        return reservation.getBranchCode().equals(localBranch.getCode());
    }

    /** A failing or silent branch is handled as "no response" instead of breaking the order. */
    private static SupplierGateway.Reply ask(Supplier<SupplierGateway.Reply> call) {
        try {
            SupplierGateway.Reply reply = call.get();
            return reply != null ? reply : SupplierGateway.Reply.noResponse("empty reply");
        } catch (RuntimeException e) {
            return SupplierGateway.Reply.noResponse("communication error: " + e.getMessage());
        }
    }

    private static String describe(SupplierGateway.Reply reply) {
        return reply.getReason() == null ? "" : " (" + reply.getReason() + ")";
    }

    private Order[] collect(OrderStatus filter) {
        synchronized (orders) {
            Order[] found = new Order[orders.size()];
            int[] count = {0};
            orders.forEachInOrder(order -> {
                if (filter == null || order.getStatus() == filter) {
                    found[count[0]++] = order;
                }
            });
            Order[] result = new Order[count[0]];
            System.arraycopy(found, 0, result, 0, count[0]);
            return result;
        }
    }
}
