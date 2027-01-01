package com.stationery.store.inventory;

import java.io.Serializable;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Session-bound, one-time form submissions for stock imports.
 * Keeps recent committed receipts so retries can acknowledge the same import
 * without calling Salespoint again. Unknown/expired tokens never start a write.
 */
public class StockImportState implements Serializable {
    private static final long serialVersionUID = 1L;
    private static final int MAX_ATTEMPTS = 64;
    private final Map<String, Attempt> attempts = new LinkedHashMap<>();

    /** Issues a separate token for each form, allowing independent browser tabs. */
    public synchronized String issueToken() {
        String token = UUID.randomUUID().toString();
        attempts.put(token, new Attempt(null, null));
        while (attempts.size() > MAX_ATTEMPTS) {
            attempts.remove(attempts.keySet().iterator().next());
        }
        return token;
    }

    public synchronized boolean recognizes(String token) {
        return token != null && attempts.containsKey(token);
    }

    /**
     * Serializes submissions within this session. The supplied transactional
     * service must return only after commit; failures leave the token retryable.
     * The callback is never stored in the HTTP session.
     */
    public synchronized Result submit(String token, String productId, long quantity,
            String actor, String note, Supplier<StockImportRecord> write) {
        Attempt attempt = token == null ? null : attempts.get(token);
        if (attempt == null) {
            throw new InvalidSubmissionException(
                    "Phiếu nhập đã hết hiệu lực. Vui lòng kiểm tra lịch sử nhập trước khi lập phiếu mới.");
        }
        String normalizedNote = note == null || note.isBlank() ? null : note.trim();
        Payload payload = new Payload(productId, quantity, actor, normalizedNote);
        if (attempt.receipt() != null) {
            if (!payload.equals(attempt.payload())) {
                throw new InvalidSubmissionException(
                        "Phiếu nhập này đã được ghi nhận với nội dung khác. Vui lòng kiểm tra lịch sử và lập phiếu mới.");
            }
            return new Result(attempt.receipt(), true);
        }

        StockImportRecord record = write.get();
        Receipt receipt = new Receipt(record.getProductName(), record.getQuantityAdded(),
                record.getStockBefore(), record.getStockAfter());
        attempts.put(token, new Attempt(payload, receipt));
        return new Result(receipt, false);
    }

    private record Payload(String productId, long quantity, String actor, String note) implements Serializable {}
    private record Attempt(Payload payload, Receipt receipt) implements Serializable {}
    public record Receipt(String productName, long quantityAdded, long stockBefore, long stockAfter)
            implements Serializable {}
    public record Result(Receipt receipt, boolean duplicate) {}

    public static class InvalidSubmissionException extends IllegalArgumentException {
        public InvalidSubmissionException(String message) { super(message); }
    }
}
