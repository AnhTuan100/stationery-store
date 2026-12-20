package com.stationery.store.inventory;

/**
 * Thrown when an inventory operation receives a non-positive or invalid quantity.
 */
public class InvalidQuantityException extends IllegalArgumentException {

    public InvalidQuantityException(String message) {
        super(message);
    }
}
