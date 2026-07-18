package io.highqps.vendor.flashsale.service;

public class DuplicatePurchaseException extends RuntimeException {
    public DuplicatePurchaseException() {
        super("User already has a reservation for this product");
    }
}
