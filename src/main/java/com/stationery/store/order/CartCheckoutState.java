package com.stationery.store.order;

import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;
import org.salespointframework.order.Order.OrderIdentifier;

/**
 * Session-scoped guard that synchronizes cart mutations/checkouts within a single
 * HTTP session and binds a one-time checkout token to the current cart version (NFR-04).
 */
public class CartCheckoutState implements Serializable {

    private static final long serialVersionUID = 1L;

    private String currentToken = nextToken();
    private String lastCompletedToken;
    private String lastCompletedOrderId;

    /** Returns the active one-time checkout token for the current cart version. */
    public synchronized String getCurrentToken() {
        return currentToken;
    }

    /** Rotates the checkout token whenever cart contents or prices change. */
    public synchronized void markCartModified() {
        this.currentToken = nextToken();
    }

    /** Checks whether {@code token} matches the most recently completed checkout. */
    public synchronized boolean isAlreadyCompleted(String token) {
        return token != null && !token.isBlank()
                && token.equals(lastCompletedToken)
                && lastCompletedOrderId != null;
    }

    /** Returns the identifier of the most recently completed order in this session. */
    public synchronized String getLastCompletedOrderId() {
        return lastCompletedOrderId;
    }

    /** Verifies whether {@code token} matches the current cart version. */
    public synchronized boolean matchesCurrent(String token) {
        return token != null && !token.isBlank() && token.equals(currentToken);
    }

    /** Records a successful checkout and rotates the token for subsequent carts. */
    public synchronized void markCompleted(String completedToken, OrderIdentifier orderId) {
        Objects.requireNonNull(completedToken, "completedToken must not be null");
        Objects.requireNonNull(orderId, "orderId must not be null");
        this.lastCompletedToken = completedToken;
        this.lastCompletedOrderId = orderId.toString();
        this.currentToken = nextToken();
    }

    private static String nextToken() {
        return UUID.randomUUID().toString();
    }
}