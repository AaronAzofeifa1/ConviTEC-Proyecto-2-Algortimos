package com.convitec.model;

import java.math.BigDecimal;

/**
 * A product sold by ConviTEC. The code is its unique identifier
 * and the natural key for the catalog tree.
 */
public final class Product {

    private final String code;
    private String name;
    private String description;
    private String category;
    private BigDecimal salePrice;

    public Product(String code, String name, String description,
                   String category, BigDecimal salePrice) {
        this.code = requireText(code, "code");
        setName(name);
        setDescription(description);
        setCategory(category);
        setSalePrice(salePrice);
    }

    public String getCode() {
        return code;
    }

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }

    public String getCategory() {
        return category;
    }

    public BigDecimal getSalePrice() {
        return salePrice;
    }

    public void setName(String name) {
        this.name = requireText(name, "name");
    }

    public void setDescription(String description) {
        this.description = requireText(description, "description");
    }

    public void setCategory(String category) {
        this.category = requireText(category, "category");
    }

    public void setSalePrice(BigDecimal salePrice) {
        if (salePrice == null || salePrice.signum() <= 0) {
            throw new IllegalArgumentException("salePrice must be greater than zero");
        }
        this.salePrice = salePrice;
    }

    private static String requireText(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " must not be empty");
        }
        return value.trim();
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof Product)) {
            return false;
        }
        return code.equals(((Product) other).code);
    }

    @Override
    public int hashCode() {
        return code.hashCode();
    }

    @Override
    public String toString() {
        return code + " - " + name + " (" + salePrice + ")";
    }
}
