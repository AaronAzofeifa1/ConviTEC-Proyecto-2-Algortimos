package com.convitec.service;

/** The branch inventory has no product with the requested code. */
public class ProductNotFoundException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public ProductNotFoundException(String code) {
        super("Product not found: " + code);
    }
}
