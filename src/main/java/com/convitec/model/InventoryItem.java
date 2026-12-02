package com.convitec.model;

/**
 * Stock of one product in one branch.
 * Reserved units are still in the warehouse but cannot be promised again.
 * The version is bumped every time the available quantity changes; confirming
 * a reservation does not change it, because the available units stay the same.
 * Methods are synchronized because local requests and messages from
 * other branches may arrive at the same time.
 */
public final class InventoryItem {

    private final Product product;
    private int quantity;
    private int reservedQuantity;
    private long version;

    public InventoryItem(Product product, int quantity) {
        this(product, quantity, 1);
    }

    /** Used to rebuild an item from disk, keeping the version already published. */
    public InventoryItem(Product product, int quantity, long version) {
        if (product == null) {
            throw new IllegalArgumentException("product must not be null");
        }
        if (quantity < 0) {
            throw new IllegalArgumentException("quantity must not be negative");
        }
        if (version < 0) {
            throw new IllegalArgumentException("version must not be negative");
        }
        this.product = product;
        this.quantity = quantity;
        this.version = version;
    }

    public Product getProduct() {
        return product;
    }

    public synchronized int getQuantity() {
        return quantity;
    }

    public synchronized int getReservedQuantity() {
        return reservedQuantity;
    }

    public synchronized int getAvailableQuantity() {
        return quantity - reservedQuantity;
    }

    public synchronized long getVersion() {
        return version;
    }

    /** Available units and version, read together so they match. */
    public synchronized Availability toAvailability() {
        return new Availability(product, getAvailableQuantity(), version);
    }

    /** Adds new units to the stock. */
    public synchronized void addStock(int amount) {
        requirePositive(amount);
        quantity = Math.addExact(quantity, amount);
        version++;
    }

    /** Reserves units. Returns false if there are not enough available. */
    public synchronized boolean reserve(int amount) {
        requirePositive(amount);
        if (amount > getAvailableQuantity()) {
            return false;
        }
        reservedQuantity += amount;
        version++;
        return true;
    }

    /** Frees reserved units, e.g. when an order is cancelled. */
    public synchronized void release(int amount) {
        requireReserved(amount);
        reservedQuantity -= amount;
        version++;
    }

    /** Removes reserved units from the stock when an order is accepted. */
    public synchronized void confirmReservation(int amount) {
        requireReserved(amount);
        reservedQuantity -= amount;
        quantity -= amount;
    }

    private void requireReserved(int amount) {
        requirePositive(amount);
        if (amount > reservedQuantity) {
            throw new IllegalStateException("amount exceeds reserved units");
        }
    }

    private static void requirePositive(int amount) {
        if (amount <= 0) {
            throw new IllegalArgumentException("amount must be greater than zero");
        }
    }

    @Override
    public synchronized String toString() {
        return product.getCode() + ": " + quantity + " units, " + reservedQuantity + " reserved (v" + version + ")";
    }
}
