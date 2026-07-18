package com.example.miaosha.service;

public class InventoryUnavailableException extends RuntimeException {
    public InventoryUnavailableException() {
        super("Inventory is not initialized");
    }
}
