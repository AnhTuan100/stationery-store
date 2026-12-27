package com.stationery.store.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.salespointframework.catalog.Product.ProductIdentifier;
import org.springframework.dao.CannotAcquireLockException;

class StockImportStateTest {
    private StockImportRecord receipt() {
        return new StockImportRecord(ProductIdentifier.of("product-1"), "Vở Campus", 2, 10, 12,
                "manager", null, LocalDateTime.of(2026, 12, 27, 10, 0));
    }

    @Test
    void concurrentRetriesCallTheTransactionalWriterOnce() throws Exception {
        var state = new StockImportState();
        String token = state.issueToken();
        var calls = new AtomicInteger();
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            Callable<StockImportState.Result> submit = () -> state.submit(token, "product-1", 2,
                    "manager", null, () -> {
                        calls.incrementAndGet();
                        entered.countDown();
                        try { if (!release.await(5, TimeUnit.SECONDS)) throw new IllegalStateException("timeout"); }
                        catch (InterruptedException ex) { Thread.currentThread().interrupt(); throw new IllegalStateException(ex); }
                        return receipt();
                    });
            var first = executor.submit(submit);
            try {
                assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();
                var second = executor.submit(submit);
                release.countDown();
                var results = List.of(first.get(5, TimeUnit.SECONDS), second.get(5, TimeUnit.SECONDS));
                assertThat(results.stream().filter(StockImportState.Result::duplicate)).hasSize(1);
                assertThat(calls).hasValue(1);
            } finally { release.countDown(); }
        }
    }

    @Test
    void completedTokenCannotBeReusedForDifferentProductQuantityActorOrNote() {
        var state = new StockImportState();
        String token = state.issueToken();
        state.submit(token, "product-1", 2, "manager", null, this::receipt);
        for (var payload : List.of(new String[]{"other", "2", "manager", ""},
                new String[]{"product-1", "3", "manager", ""},
                new String[]{"product-1", "2", "other", ""},
                new String[]{"product-1", "2", "manager", "changed"})) {
            assertThatThrownBy(() -> state.submit(token, payload[0], Long.parseLong(payload[1]),
                    payload[2], payload[3], () -> { throw new AssertionError("must not write"); }))
                    .isInstanceOf(StockImportState.InvalidSubmissionException.class);
        }
    }

    @Test
    void transactionFailureLeavesTokenAvailableForRetry() {
        var state = new StockImportState();
        String token = state.issueToken();
        assertThatThrownBy(() -> state.submit(token, "product-1", 2, "manager", null,
                () -> { throw new CannotAcquireLockException("rolled back"); }))
                .isInstanceOf(CannotAcquireLockException.class);
        assertThat(state.submit(token, "product-1", 2, "manager", null, this::receipt).duplicate()).isFalse();
        assertThat(state.submit(token, "product-1", 2, "manager", " ",
                () -> { throw new AssertionError("must not write"); }).duplicate()).isTrue();
    }

    @Test
    void independentFormsWithTheSameContentsAreBothAllowed() {
        var state = new StockImportState();
        String first = state.issueToken(), second = state.issueToken();
        var calls = new AtomicInteger();
        for (String token : List.of(first, second)) {
            assertThat(state.submit(token, "product-1", 2, "manager", null,
                    () -> { calls.incrementAndGet(); return receipt(); }).duplicate()).isFalse();
        }
        assertThat(calls).hasValue(2);
    }

    @Test
    void unknownAndEvictedTokensNeverStartAnImport() {
        var state = new StockImportState();
        String old = state.issueToken();
        for (int i = 0; i < 64; i++) state.issueToken();
        assertThat(state.recognizes(old)).isFalse();
        for (String token : new String[]{null, "unknown", old}) {
            assertThatThrownBy(() -> state.submit(token, "product-1", 2, "manager", null,
                    () -> { throw new AssertionError("must not write"); }))
                    .isInstanceOf(StockImportState.InvalidSubmissionException.class);
        }
    }

    @Test
    void serializedSessionRetainsCommittedReceiptWithoutStoringTheCallback() throws Exception {
        var state = new StockImportState();
        String token = state.issueToken();
        state.submit(token, "product-1", 2, "manager", null, this::receipt);
        var buffer = new ByteArrayOutputStream();
        try (var output = new ObjectOutputStream(buffer)) { output.writeObject(state); }
        StockImportState restored;
        try (var input = new ObjectInputStream(new ByteArrayInputStream(buffer.toByteArray()))) {
            restored = (StockImportState) input.readObject();
        }
        assertThat(restored.submit(token, "product-1", 2, "manager", null,
                () -> { throw new AssertionError("must not write"); }).duplicate()).isTrue();
    }
}
