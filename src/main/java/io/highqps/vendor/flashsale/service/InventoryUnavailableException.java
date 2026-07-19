package io.highqps.vendor.flashsale.service;

public class InventoryUnavailableException extends RuntimeException {
    public InventoryUnavailableException() {
        super("Inventory admission is unavailable");
    }

    public InventoryUnavailableException(Throwable cause) {
        super("Inventory admission is unavailable", cause);
    }
}
