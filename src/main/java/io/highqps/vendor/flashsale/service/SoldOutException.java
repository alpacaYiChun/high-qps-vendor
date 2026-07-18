package io.highqps.vendor.flashsale.service;

public class SoldOutException extends RuntimeException {
    public SoldOutException() {
        super("Product is sold out");
    }
}
