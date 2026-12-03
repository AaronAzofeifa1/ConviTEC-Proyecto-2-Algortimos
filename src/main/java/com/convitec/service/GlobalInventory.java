package com.convitec.service;

import com.convitec.model.Availability;
import com.convitec.model.Product;
import com.convitec.structures.AvlTree;

/**
 * Global view of the stock of all branches, as seen from one branch.
 *
 * The local branch is always read live from its own {@link InventoryService}.
 * For the other branches it keeps the last availability each one announced.
 * Every figure carries a version, and an announcement is applied only if its
 * version is newer than the one already stored, so late or repeated messages
 * can never overwrite fresher data.
 *
 * This is only a copy used to show and to choose suppliers. The supplier
 * branch always checks its own stock before accepting a reservation.
 */
public final class GlobalInventory {

    private static final class RemoteBranch {
        private final String code;
        private final AvlTree<String, Availability> products = new AvlTree<>();

        private RemoteBranch(String code) {
            this.code = code;
        }
    }

    private static final class BranchQuantity {
        private final String branchCode;
        private final int quantity;

        private BranchQuantity(String branchCode, int quantity) {
            this.branchCode = branchCode;
            this.quantity = quantity;
        }
    }

    private static final class EntryBuilder {
        private final Product product;
        private final AvlTree<String, BranchQuantity> quantities = new AvlTree<>();

        private EntryBuilder(Product product) {
            this.product = product;
        }

        private Entry build() {
            String[] codes = new String[quantities.size()];
            int[] amounts = new int[quantities.size()];
            int[] index = {0};
            quantities.forEachInOrder(bq -> {
                codes[index[0]] = bq.branchCode;
                amounts[index[0]] = bq.quantity;
                index[0]++;
            });
            return new Entry(product, codes, amounts);
        }
    }

    /** One product of the global catalog and how many units each branch reports. */
    public static final class Entry {
        private final Product product;
        private final String[] branchCodes;
        private final int[] quantities;

        private Entry(Product product, String[] branchCodes, int[] quantities) {
            this.product = product;
            this.branchCodes = branchCodes;
            this.quantities = quantities;
        }

        public Product getProduct() {
            return product;
        }

        /** Branches that report this product, sorted by code. */
        public String[] getBranchCodes() {
            return branchCodes.clone();
        }

        /** Available units, in the same order as {@link #getBranchCodes()}. */
        public int[] getQuantities() {
            return quantities.clone();
        }

        public int getTotalAvailable() {
            int total = 0;
            for (int quantity : quantities) {
                total += quantity;
            }
            return total;
        }
    }

    private final String localBranchCode;
    private final InventoryService local;
    private final AvlTree<String, RemoteBranch> remoteBranches = new AvlTree<>();

    public GlobalInventory(String localBranchCode, InventoryService local) {
        if (local == null) {
            throw new IllegalArgumentException("local inventory must not be null");
        }
        this.localBranchCode = requireText(localBranchCode, "localBranchCode");
        this.local = local;
    }

    public synchronized Product findProduct(String code) {
        Availability localItem = local.findAvailability(code);
        if (localItem != null) return localItem.getProduct();
        String[] branches = findBranchesWithMetadata(code);
        return branches.length == 0 ? null : getAvailability(branches[0], code).getProduct();
    }

    private String[] findBranchesWithMetadata(String code) {
        String[] found = new String[remoteBranches.size()];
        int[] count = {0};
        remoteBranches.forEachInOrder(branch -> {
            if (branch.products.contains(code)) found[count[0]++] = branch.code;
        });
        return java.util.Arrays.copyOf(found, count[0]);
    }

    public static final class BranchStock {
        private final String branchCode;
        private final int available;
        BranchStock(String branchCode, int available) {
            this.branchCode = branchCode;
            this.available = available;
        }
        public String getBranchCode() { return branchCode; }
        public int getAvailable() { return available; }
    }

    public synchronized BranchStock[] findRemoteStock(String code) {
        String[] branches = findBranchesWithMetadata(code);
        BranchStock[] stock = new BranchStock[branches.length];
        int count = 0;
        for (String branch : branches) {
            int available = getAvailableQuantity(branch, code);
            if (available > 0) stock[count++] = new BranchStock(branch, available);
        }
        stock = java.util.Arrays.copyOf(stock, count);
        // Inserción estable por disponibilidad; el recorrido previo ya ordenó los códigos.
        for (int i = 1; i < stock.length; i++) {
            BranchStock actual = stock[i];
            int j = i;
            while (j > 0 && stock[j-1].available < actual.available) {
                stock[j] = stock[j-1];
                j--;
            }
            stock[j] = actual;
        }
        return stock;
    }

    public String getLocalBranchCode() {
        return localBranchCode;
    }

    /**
     * Applies an announcement from another branch.
     * Returns false if it was ignored: it came from this same branch (that change
     * is already in the local inventory) or its version is not newer than the stored one.
     */
    public synchronized boolean applyUpdate(String originBranch, Availability update) {
        String origin = requireText(originBranch, "originBranch");
        if (update == null) {
            throw new IllegalArgumentException("update must not be null");
        }
        if (origin.equals(localBranchCode)) {
            return false;
        }
        RemoteBranch branch = remoteBranches.find(origin);
        if (branch == null) {
            branch = new RemoteBranch(origin);
            remoteBranches.insert(origin, branch);
        }
        String code = update.getProduct().getCode();
        Availability current = branch.products.find(code);
        if (current != null) {
            if (current.getVersion() >= update.getVersion()) {
                return false;
            }
            branch.products.remove(code);
        }
        return branch.products.insert(code, update);
    }

    /**
     * Applies the full copy a branch sent after being asked for it. Each entry
     * follows the same version rule as a single update, so an announcement that
     * arrived while the copy was travelling is not lost.
     * Returns how many entries changed this view.
     */
    public synchronized int applySnapshot(String originBranch, Availability[] snapshot) {
        requireText(originBranch, "originBranch");
        if (snapshot == null) {
            throw new IllegalArgumentException("snapshot must not be null");
        }
        int applied = 0;
        for (Availability availability : snapshot) {
            if (applyUpdate(originBranch, availability)) {
                applied++;
            }
        }
        return applied;
    }

    /** Availability of a product in a branch, or null if that branch has not reported it. */
    public synchronized Availability getAvailability(String branchCode, String productCode) {
        String branch = requireText(branchCode, "branchCode");
        String code = requireText(productCode, "productCode");
        if (branch.equals(localBranchCode)) {
            return local.findAvailability(code);
        }
        RemoteBranch remote = remoteBranches.find(branch);
        return remote == null ? null : remote.products.find(code);
    }

    /** Available units of a product in a branch, or zero if unknown. */
    public synchronized int getAvailableQuantity(String branchCode, String productCode) {
        Availability availability = getAvailability(branchCode, productCode);
        return availability == null ? 0 : availability.getAvailable();
    }

    /**
     * Branches that seem to have at least the quantity requested: the local branch
     * first, then the others sorted by code. Since this is a copy, the supplier
     * can still reject the reservation.
     */
    public synchronized String[] findBranchesWith(String productCode, int quantity) {
        String code = requireText(productCode, "productCode");
        if (quantity <= 0) {
            throw new IllegalArgumentException("quantity must be greater than zero");
        }
        String[] found = new String[remoteBranches.size() + 1];
        int[] count = {0};
        if (local.getAvailableQuantity(code) >= quantity) {
            found[count[0]++] = localBranchCode;
        }
        remoteBranches.forEachInOrder(branch -> {
            Availability availability = branch.products.find(code);
            if (availability != null && availability.getAvailable() >= quantity) {
                found[count[0]++] = branch.code;
            }
        });
        String[] result = new String[count[0]];
        System.arraycopy(found, 0, result, 0, count[0]);
        return result;
    }

    /**
     * The global catalog sorted by product code, with the availability each branch
     * reports. If branches disagree on the name or price of a product, the local
     * data wins, and otherwise the first branch seen.
     */
    public synchronized Entry[] getCatalog() {
        AvlTree<String, EntryBuilder> builders = new AvlTree<>();
        for (Availability availability : local.getAvailabilitySnapshot()) {
            addToCatalog(builders, localBranchCode, availability);
        }
        remoteBranches.forEachInOrder(branch ->
                branch.products.forEachInOrder(availability ->
                        addToCatalog(builders, branch.code, availability)));
        Entry[] result = new Entry[builders.size()];
        int[] index = {0};
        builders.forEachInOrder(builder -> result[index[0]++] = builder.build());
        return result;
    }

    private static void addToCatalog(AvlTree<String, EntryBuilder> builders,
                                     String branchCode, Availability availability) {
        String code = availability.getProduct().getCode();
        EntryBuilder builder = builders.find(code);
        if (builder == null) {
            builder = new EntryBuilder(availability.getProduct());
            builders.insert(code, builder);
        }
        builder.quantities.insert(branchCode, new BranchQuantity(branchCode, availability.getAvailable()));
    }

    private static String requireText(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " must not be empty");
        }
        return value.trim();
    }
}
