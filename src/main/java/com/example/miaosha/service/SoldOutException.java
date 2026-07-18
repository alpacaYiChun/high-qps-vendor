package com.example.miaosha.service;

public class SoldOutException extends RuntimeException {
    public SoldOutException() {
        super("Product is sold out");
    }
}
