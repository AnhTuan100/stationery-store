package com.stationery.store.order;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import org.springframework.stereotype.Component;
import org.salespointframework.payment.PaymentMethod;
/**
 * Registry that resolves available {@link SimulatedPaymentStrategy} beans by code.
 */
@Component
public class PaymentStrategyRegistry {

    private final Map<String, SimulatedPaymentStrategy> strategiesByCode;

    public PaymentStrategyRegistry(List<SimulatedPaymentStrategy> strategies) {
        Objects.requireNonNull(strategies, "strategies must not be null");
        Map<String, SimulatedPaymentStrategy> map = new LinkedHashMap<>();
        for (SimulatedPaymentStrategy strategy : strategies) {
            map.put(strategy.getCode().toUpperCase(Locale.ROOT), strategy);
        }
        this.strategiesByCode = Map.copyOf(map);
    }

    public SimulatedPaymentStrategy resolve(String code) {
        if (code == null || code.isBlank()) {
            throw new PaymentFailedException("Vui lòng chọn phương thức thanh toán.");
        }
        SimulatedPaymentStrategy strategy = strategiesByCode.get(code.strip().toUpperCase(Locale.ROOT));
        if (strategy == null) {
            throw new PaymentFailedException("Phương thức thanh toán không được hỗ trợ: " + code);
        }
        return strategy;
    }

    public List<SimulatedPaymentStrategy> getAvailableStrategies() {
        return List.copyOf(strategiesByCode.values());
    }
    /**
     * Resolves the Vietnamese display label for a stored Salespoint {@link PaymentMethod}
     * without requiring controllers to branch on concrete payment classes (OCP).
     */
    public String formatDisplayName(PaymentMethod paymentMethod) {
        if (paymentMethod == null) {
            return "-";
        }
        for (SimulatedPaymentStrategy strategy : strategiesByCode.values()) {
            PaymentMethod candidate = strategy.createPaymentMethod();
            if (paymentMethod.equals(candidate) || paymentMethod.getClass().equals(candidate.getClass())) {
                return strategy.getDisplayName();
            }
        }
        return paymentMethod.toString();
    }
}