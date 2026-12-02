package com.convitec.model;

/**
 * Immutable picture of how many units of a product a branch can still
 * promise, plus the version of that figure. The version grows with every
 * change, so a receiver can tell which of two notices is the newer one.
 */
public final class Availability {

    private final Product product;
    private final int available;
    private final long version;

    public Availability(Product product, int available, long version) {
        if (product == null) {
            throw new IllegalArgumentException("product must not be null");
        }
        if (available < 0) {
            throw new IllegalArgumentException("available must not be negative");
        }
        if (version < 0) {
            throw new IllegalArgumentException("version must not be negative");
        }
        this.product = product;
        this.available = available;
        this.version = version;
    }

    public Product getProduct() {
        return product;
    }

    public int getAvailable() {
        return available;
    }

    public long getVersion() {
        return version;
    }

    @Override
    public String toString() {
        return product.getCode() + ": " + available + " available (v" + version + ")";
    }
}
