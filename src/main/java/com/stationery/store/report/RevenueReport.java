package com.stationery.store.report;

import java.time.LocalDate;
import java.util.List;
import javax.money.MonetaryAmount;

public record RevenueReport(long orderCount, MonetaryAmount total, List<Bucket> buckets) {
    public record Bucket(LocalDate date, long orderCount, MonetaryAmount revenue) {}
}
