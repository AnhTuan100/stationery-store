package com.stationery.store.report;

import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import javax.money.MonetaryAmount;
import org.javamoney.moneta.Money;
import org.salespointframework.order.Order;
import org.salespointframework.order.OrderManagement;
import org.salespointframework.order.OrderStatus;
import org.salespointframework.time.Interval;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** EX-02: read-only aggregation of completed Salespoint orders, using their stored totals. */
@Service
@Transactional(readOnly = true)
public class RevenueService {
    private final OrderManagement<Order> orders;

    public RevenueService(OrderManagement<Order> orders) { this.orders = orders; }

    public RevenueReport byDay(YearMonth month) {
        checkYear(month.getYear());
        return summarize(month.atDay(1), month.plusMonths(1).atDay(1), false);
    }

    public RevenueReport byMonth(Year year) {
        checkYear(year.getValue());
        return summarize(year.atDay(1), year.plusYears(1).atDay(1), true);
    }

    private RevenueReport summarize(LocalDate start, LocalDate end, boolean monthly) {
        var interval = Interval.from(start.atStartOfDay()).to(end.atStartOfDay());
        var grouped = orders.findBy(interval).stream()
                .filter(order -> order.getOrderStatus() == OrderStatus.COMPLETED)
                .filter(order -> order.getDateCreated() != null)
                .filter(order -> !order.getDateCreated().isBefore(start.atStartOfDay())
                        && order.getDateCreated().isBefore(end.atStartOfDay()))
                .collect(Collectors.groupingBy(order -> monthly
                        ? order.getDateCreated().toLocalDate().withDayOfMonth(1)
                        : order.getDateCreated().toLocalDate()));
        List<RevenueReport.Bucket> buckets = new ArrayList<>();
        for (LocalDate date = start; date.isBefore(end); date = monthly ? date.plusMonths(1) : date.plusDays(1)) {
            var matching = grouped.getOrDefault(date, List.of());
            MonetaryAmount amount = matching.stream().map(Order::getTotal)
                    .reduce(Money.of(0, "VND"), MonetaryAmount::add);
            buckets.add(new RevenueReport.Bucket(date, matching.size(), amount));
        }
        long count = buckets.stream().mapToLong(RevenueReport.Bucket::orderCount).sum();
        MonetaryAmount total = buckets.stream().map(RevenueReport.Bucket::revenue)
                .reduce(Money.of(0, "VND"), MonetaryAmount::add);
        return new RevenueReport(count, total, List.copyOf(buckets));
    }

    private void checkYear(int year) {
        if (year < 2000 || year > 2100) throw new IllegalArgumentException("Vui lòng chọn năm từ 2000 đến 2100.");
    }
}
