package com.convitec.service;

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

    /** Adds a product to the inventory. Returns false if its code already exists. */
    public synchronized boolean registerProduct(Product product, int initialQuantity) {
        InventoryItem item = new InventoryItem(product, initialQuantity);
        return items.insert(product.getCode(), item);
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
        getItem(code).addStock(amount);
    }

    /** Returns false if there are not enough available units. */
    public synchronized boolean reserve(String code, int amount) {
        return getItem(code).reserve(amount);
    }

    public synchronized void release(String code, int amount) {
        getItem(code).release(amount);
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

    private static String normalize(String code) {
        if (code == null || code.isBlank()) {
            throw new IllegalArgumentException("code must not be empty");
        }
        return code.trim();
    }
}
