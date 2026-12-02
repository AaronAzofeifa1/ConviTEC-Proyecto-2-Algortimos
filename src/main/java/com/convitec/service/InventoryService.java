package com.convitec.service;

import com.convitec.model.Availability;
import com.convitec.model.InventoryItem;
import com.convitec.model.Product;
import com.convitec.structures.AvlTree;

/**
 * Operations on the local inventory of one branch, indexed by product code.
 * All access to the tree is synchronized because rotations must not be
 * observed halfway by another thread.
 */
public final class InventoryService {

    private final AvlTree<String, InventoryItem> items = new AvlTree<>();
    private AvailabilityListener listener;

    /** Sets who is told about availability changes. Null stops the notices. */
    public synchronized void setAvailabilityListener(AvailabilityListener listener) {
        this.listener = listener;
    }

    /** Adds a new product (version 1) and announces it. Returns false if its code already exists. */
    public synchronized boolean registerProduct(Product product, int initialQuantity) {
        InventoryItem item = new InventoryItem(product, initialQuantity);
        boolean inserted = items.insert(product.getCode(), item);
        if (inserted) {
            notifyChange(item);
        }
        return inserted;
    }

    /** Rebuilds a product read from disk with its saved version. No notice is sent. */
    public synchronized boolean registerProduct(Product product, int quantity, long version) {
        return items.insert(product.getCode(), new InventoryItem(product, quantity, version));
    }

    /**
     * Removes a product. Returns false if it does not exist.
     * A product with reserved units cannot be removed.
     */
    public synchronized boolean removeProduct(String code) {
        InventoryItem item = items.find(normalize(code));
        if (item == null) {
            return false;
        }
        if (item.getReservedQuantity() > 0) {
            throw new IllegalStateException("Product has reserved units: " + code);
        }
        return items.remove(item.getProduct().getCode());
    }

    public synchronized boolean hasProduct(String code) {
        return items.contains(normalize(code));
    }

    public synchronized InventoryItem getItem(String code) {
        InventoryItem item = items.find(normalize(code));
        if (item == null) {
            throw new ProductNotFoundException(code);
        }
        return item;
    }

    /** Available units, or zero if the branch does not carry the product. */
    public synchronized int getAvailableQuantity(String code) {
        InventoryItem item = items.find(normalize(code));
        return item == null ? 0 : item.getAvailableQuantity();
    }

    public synchronized void addStock(String code, int amount) {
        InventoryItem item = getItem(code);
        item.addStock(amount);
        notifyChange(item);
    }

    /** Returns false if there are not enough available units. */
    public synchronized boolean reserve(String code, int amount) {
        InventoryItem item = getItem(code);
        boolean reserved = item.reserve(amount);
        if (reserved) {
            notifyChange(item);
        }
        return reserved;
    }

    public synchronized void release(String code, int amount) {
        InventoryItem item = getItem(code);
        item.release(amount);
        notifyChange(item);
    }

    public synchronized void confirmReservation(String code, int amount) {
        getItem(code).confirmReservation(amount);
    }

    public synchronized int getProductCount() {
        return items.size();
    }

    /** Returns all items sorted by product code. */
    public synchronized InventoryItem[] listItems() {
        InventoryItem[] result = new InventoryItem[items.size()];
        int[] index = {0};
        items.forEachInOrder(item -> result[index[0]++] = item);
        return result;
    }

    /** Availability of one product, or null if the branch does not carry it. */
    public synchronized Availability findAvailability(String code) {
        InventoryItem item = items.find(normalize(code));
        return item == null ? null : item.toAvailability();
    }

    /** Availability of every product sorted by code: the copy sent to a branch that asks for it. */
    public synchronized Availability[] getAvailabilitySnapshot() {
        Availability[] result = new Availability[items.size()];
        int[] index = {0};
        items.forEachInOrder(item -> result[index[0]++] = item.toAvailability());
        return result;
    }

    /** A failing listener must not leave the caller thinking the change did not happen. */
    private void notifyChange(InventoryItem item) {
        if (listener == null) {
            return;
        }
        try {
            listener.onAvailabilityChanged(item.toAvailability());
        } catch (RuntimeException e) {
            System.err.println("Availability listener failed for "
                    + item.getProduct().getCode() + ": " + e.getMessage());
        }
    }

    private static String normalize(String code) {
        if (code == null || code.isBlank()) {
            throw new IllegalArgumentException("code must not be empty");
        }
        return code.trim();
    }
}
