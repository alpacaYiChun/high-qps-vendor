package com.example.miaosha.service;

public class OrderExpiredException extends RuntimeException {
    public OrderExpiredException() {
        super("Order payment window has expired");
    }
}
