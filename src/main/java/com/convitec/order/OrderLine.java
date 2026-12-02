package com.convitec.order;

import com.convitec.model.Product;
import java.math.BigDecimal;

/** A product requested in an order, with the price it had at that moment. */
public final class OrderLine {

    private final String productCode;
    private final String productName;
    private final BigDecimal unitPrice;
    private final int quantity;

    public OrderLine(String productCode, String productName, BigDecimal unitPrice, int quantity) {
        if (productCode == null || productCode.isBlank()) {
            throw new IllegalArgumentException("productCode must not be empty");
        }
        if (unitPrice == null || unitPrice.signum() <= 0) {
            throw new IllegalArgumentException("unitPrice must be greater than zero");
        }
        if (quantity <= 0) {
            throw new IllegalArgumentException("quantity must be greater than zero");
        }
        this.productCode = productCode;
        this.productName = productName;
        this.unitPrice = unitPrice;
        this.quantity = quantity;
    }

    OrderLine(Product product, int quantity) {
        this(product.getCode(), product.getName(), product.getSalePrice(), quantity);
    }

    public String getProductCode() {
        return productCode;
    }

    public String getProductName() {
        return productName;
    }

    public BigDecimal getUnitPrice() {
        return unitPrice;
    }

    public int getQuantity() {
        return quantity;
    }

    public BigDecimal getSubtotal() {
        return unitPrice.multiply(BigDecimal.valueOf(quantity));
    }
}
