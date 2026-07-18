package io.highqps.vendor.flashsale.service;

public class InventoryUnavailableException extends RuntimeException {
    public InventoryUnavailableException() {
        super("Inventory is not initialized");
    }
}
