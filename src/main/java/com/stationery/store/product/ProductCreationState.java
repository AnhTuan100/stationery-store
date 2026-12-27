package com.stationery.store.product;

import java.io.Serializable;
import java.util.LinkedHashMap;
import java.util.UUID;

/** Tracks one committed creation per form within the manager's session. */
public class ProductCreationState implements Serializable {
    private static final long serialVersionUID = 1L;
    private static final int MAX_FORMS = 64;
    private final LinkedHashMap<String, Boolean> forms = new LinkedHashMap<>();

    public synchronized String issueToken() {
        String token = UUID.randomUUID().toString();
        forms.put(token, false);
        if (forms.size() > MAX_FORMS) {
            forms.pollFirstEntry();
        }
        return token;
    }

    public synchronized boolean recognizes(String token) {
        return forms.containsKey(token);
    }

    public synchronized Result submit(String token, Runnable create) {
        Boolean completed = forms.get(token);
        if (completed == null) {
            return Result.EXPIRED;
        }
        if (completed) {
            return Result.ALREADY_CREATED;
        }
        // The transactional service must commit before this form is marked as used.
        create.run();
        forms.put(token, true);
        return Result.CREATED;
    }

    public enum Result { CREATED, ALREADY_CREATED, EXPIRED }
}
