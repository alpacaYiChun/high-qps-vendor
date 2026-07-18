package io.highqps.vendor.flashsale.service;

public class OrderExpiredException extends RuntimeException {
    public OrderExpiredException() {
        super("Order payment window has expired");
    }
}
