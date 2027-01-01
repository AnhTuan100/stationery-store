package com.stationery.store.report;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import java.time.*;
import org.javamoney.moneta.Money;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.salespointframework.catalog.Product;
import org.salespointframework.order.*;
import org.salespointframework.payment.Cash;
import org.salespointframework.quantity.Quantity;
import org.salespointframework.time.Interval;
import org.salespointframework.useraccount.UserAccount.UserAccountIdentifier;
import org.springframework.data.util.Streamable;

@ExtendWith(MockitoExtension.class)
class RevenueServiceTest {
    @Mock OrderManagement<Order> orders;
    @InjectMocks RevenueService revenue;

    @Test
    void dailyReportIncludesLeapDayAndExcludesNextPeriodAndUncompletedOrders() {
        var first = LocalDateTime.of(2028, 2, 1, 0, 0);
        var last = LocalDateTime.of(2028, 2, 29, 23, 59, 59);
        var matching = Streamable.of(
                order(first, OrderStatus.COMPLETED, 10000), order(last, OrderStatus.COMPLETED, 20000),
                order(first.minusNanos(1), OrderStatus.COMPLETED, 99999),
                order(LocalDateTime.of(2028, 3, 1, 0, 0), OrderStatus.COMPLETED, 99999),
                order(first, OrderStatus.OPEN, 99999), order(first, OrderStatus.PAID, 99999),
                order(first, OrderStatus.CANCELED, 99999));
        when(orders.findBy(any(Interval.class))).thenReturn(matching);

        var result = revenue.byDay(YearMonth.of(2028, 2));

        assertThat(result.buckets()).hasSize(29);
        assertThat(result.orderCount()).isEqualTo(2);
        assertThat(result.total()).isEqualTo(Money.of(30000, "VND"));
        assertThat(result.buckets().get(28).revenue()).isEqualTo(Money.of(20000, "VND"));
        var interval = ArgumentCaptor.forClass(Interval.class);
        verify(orders).findBy(interval.capture());
        assertThat(interval.getValue().getStart()).isEqualTo(first);
        assertThat(interval.getValue().getEnd()).isEqualTo(LocalDateTime.of(2028, 3, 1, 0, 0));
    }

    @Test
    void monthlyReportHasTwelveBucketsAndCorrectYearBoundary() {
        var matching = Streamable.of(
                order(LocalDateTime.of(2026, 1, 1, 0, 0), OrderStatus.COMPLETED, 5000),
                order(LocalDateTime.of(2026, 12, 31, 23, 59), OrderStatus.COMPLETED, 15000),
                order(LocalDateTime.of(2027, 1, 1, 0, 0), OrderStatus.COMPLETED, 99999));
        when(orders.findBy(any(Interval.class))).thenReturn(matching);
        var result = revenue.byMonth(Year.of(2026));
        assertThat(result.buckets()).hasSize(12);
        assertThat(result.orderCount()).isEqualTo(2);
        assertThat(result.total()).isEqualTo(Money.of(20000, "VND"));
        assertThat(result.buckets().get(0).revenue()).isEqualTo(Money.of(5000, "VND"));
        assertThat(result.buckets().get(11).revenue()).isEqualTo(Money.of(15000, "VND"));
    }

    @Test
    void zeroRevenueComesFromNoCompletedOrdersAndUsesVnd() {
        when(orders.findBy(any(Interval.class))).thenReturn(Streamable.empty());
        var result = revenue.byDay(YearMonth.of(2026, 4));
        assertThat(result.orderCount()).isZero();
        assertThat(result.total()).isEqualTo(Money.of(0, "VND"));
        assertThat(result.buckets()).hasSize(30).allSatisfy(bucket -> {
            assertThat(bucket.orderCount()).isZero();
            assertThat(bucket.revenue()).isEqualTo(Money.of(0, "VND"));
        });
    }

    @Test
    void reportUsesStoredOrderPriceAndCountsOneOrderWithMultipleLinesOnce() {
        var pen = new Product("Bút bi", Money.of(5000, "VND"));
        var saved = new Order(UserAccountIdentifier.of("staff"), Cash.CASH);
        saved.addOrderLine(pen, Quantity.of(2));
        saved.addOrderLine(new Product("Vở", Money.of(15000, "VND")), Quantity.of(1));
        saved.addChargeLine(Money.of(0, "VND"), "Phí dịch vụ");
        pen.setPrice(Money.of(9000, "VND"));
        Order persisted = order(LocalDateTime.of(2026, 12, 23, 10, 0), OrderStatus.COMPLETED, 25000);
        when(persisted.getTotal()).thenReturn(saved.getTotal());
        when(orders.findBy(any(Interval.class))).thenReturn(Streamable.of(persisted));
        var result = revenue.byDay(YearMonth.of(2026, 12));
        assertThat(result.orderCount()).isEqualTo(1);
        assertThat(result.total()).isEqualTo(Money.of(25000, "VND"));
    }

    @Test
    void rejectsUnsupportedYearsBeforeQuerying() {
        assertThatThrownBy(() -> revenue.byMonth(Year.of(1999))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> revenue.byDay(YearMonth.of(2101, 1))).isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(orders);
    }

    private Order order(LocalDateTime date, OrderStatus status, long total) {
        Order order = mock(Order.class);
        when(order.getOrderStatus()).thenReturn(status);
        lenient().when(order.getDateCreated()).thenReturn(date);
        lenient().when(order.getTotal()).thenReturn(Money.of(total, "VND"));
        return order;
    }
}
