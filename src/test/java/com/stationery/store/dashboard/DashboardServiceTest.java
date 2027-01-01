package com.stationery.store.dashboard;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import com.stationery.store.inventory.InventoryService;
import com.stationery.store.product.*;
import com.stationery.store.order.OrderHistoryRepository;
import org.springframework.data.domain.SliceImpl;
import java.time.LocalDateTime;
import java.util.List;
import org.javamoney.moneta.Money;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.salespointframework.catalog.Product;
import org.salespointframework.inventory.UniqueInventoryItem;
import org.salespointframework.order.*;
import org.salespointframework.quantity.Quantity;
import org.salespointframework.time.BusinessTime;
import org.salespointframework.useraccount.*;
import org.springframework.data.util.Streamable;

@ExtendWith(MockitoExtension.class)
class DashboardServiceTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 23, 10, 0);
    @Mock OrderHistoryRepository orders;
    @Mock InventoryService inventory;
    @Mock com.stationery.store.inventory.StockAlertService stockAlerts;
    @Mock ProductService products;
    @Mock BusinessTime businessTime;
    @Mock UserAccount user;
    DashboardService dashboard;

    @BeforeEach
    void setUp() {
        dashboard = new DashboardService(orders, inventory, products, businessTime, stockAlerts);
        when(businessTime.getTime()).thenReturn(NOW);
        when(products.search("")).thenReturn(List.of());
        when(inventory.findAllItems()).thenReturn(Streamable.empty());
    }

    @Test
    void managerCountsOnlyCompletedOrdersWithinTheBusinessDay() {
        when(user.hasRole(Role.of("MANAGER"))).thenReturn(true);
        Order midnight = order("midnight", "staff", NOW.toLocalDate().atStartOfDay(), 12000);
        Order today = order("today", "manager", NOW, 25000);
        when(orders.findByOrderStatusAndDateCreatedGreaterThanEqualAndDateCreatedLessThan(
                OrderStatus.COMPLETED, NOW.toLocalDate().atStartOfDay(),
                NOW.toLocalDate().plusDays(1).atStartOfDay())).thenReturn(List.of(midnight, today));
        when(orders.findByOrderStatus(eq(OrderStatus.COMPLETED), any()))
                .thenReturn(new SliceImpl<>(List.of(today, midnight)));

        var result = dashboard.overviewFor(user);

        assertThat(result.manager()).isTrue();
        assertThat(result.ordersToday()).isEqualTo(2);
        assertThat(result.salesToday()).isEqualTo(Money.of(37000, "VND"));
        verify(orders, never()).findByOrderStatusAndUserAccountIdentifier(any(), any(), any());
    }

    @Test
    void staffNeverReceivesAnotherCashiersOrdersOrTotals() {
        when(user.hasRole(Role.of("MANAGER"))).thenReturn(false);
        var owner = UserAccount.UserAccountIdentifier.of("staff");
        when(user.getId()).thenReturn(owner);
        Order own = order("own", "staff", NOW, 15000);
        when(orders.findByOrderStatusAndUserAccountIdentifierAndDateCreatedGreaterThanEqualAndDateCreatedLessThan(
                eq(OrderStatus.COMPLETED), eq(owner), any(), any())).thenReturn(List.of(own));
        when(orders.findByOrderStatusAndUserAccountIdentifier(eq(OrderStatus.COMPLETED), eq(owner), any()))
                .thenReturn(new SliceImpl<>(List.of(own)));

        var result = dashboard.overviewFor(user);

        assertThat(result.manager()).isFalse();
        assertThat(result.ordersToday()).isEqualTo(1);
        assertThat(result.salesToday()).isEqualTo(Money.of(15000, "VND"));
        assertThat(result.recentOrders()).extracting(DashboardView.RecentOrder::id).containsExactly("own");
        verify(orders, never()).findByOrderStatus(any(), any());
    }

    @Test
    void emptyDashboardUsesVndZeroAndDoesNotInventActivity() {
        when(user.hasRole(Role.of("MANAGER"))).thenReturn(true);
        when(orders.findByOrderStatus(eq(OrderStatus.COMPLETED), any())).thenReturn(new SliceImpl<>(List.of()));

        var result = dashboard.overviewFor(user);

        assertThat(result.ordersToday()).isZero();
        assertThat(result.salesToday()).isEqualTo(Money.of(0, "VND"));
        assertThat(result.recentOrders()).isEmpty();
        assertThat(result.outOfStockProducts()).isEmpty();
    }

    @Test
    void outOfStockNoticeExcludesDiscontinuedAndAvailableProducts() {
        when(user.hasRole(Role.of("MANAGER"))).thenReturn(true);
        when(orders.findByOrderStatus(eq(OrderStatus.COMPLETED), any())).thenReturn(new SliceImpl<>(List.of()));
        var pen = new Product("Bút bi", Money.of(5000, "VND"));
        var book = new Product("Vở", Money.of(15000, "VND"));
        var old = new Product("Mẫu ngừng bán", Money.of(1000, "VND"));
        var oldDetails = new ProductDetails(old.getId(), "Thiên Long", "Cây");
        oldDetails.discontinue();
        when(products.search("")).thenReturn(List.of(
                new ProductView(pen, new ProductDetails(pen.getId(), "Thiên Long", "Cây")),
                new ProductView(book, new ProductDetails(book.getId(), "Hồng Hà", "Quyển")),
                new ProductView(old, oldDetails)));
        when(inventory.findAllItems()).thenReturn(Streamable.of(
                new UniqueInventoryItem(pen, Quantity.of(0)),
                new UniqueInventoryItem(book, Quantity.of(3)),
                new UniqueInventoryItem(old, Quantity.of(0))));

        var result = dashboard.overviewFor(user);

        verify(products).search("");
        verify(inventory).findAllItems();
        verify(stockAlerts).from(anyList(), anyList());
        assertThat(result.activeProducts()).isEqualTo(2);
        assertThat(result.outOfStockCount()).isEqualTo(1);
        assertThat(result.outOfStockProducts()).extracting(DashboardView.StockNotice::name).containsExactly("Bút bi");
    }

    private Order order(String id, String cashier, LocalDateTime date, long amount) {
        Order order = mock(Order.class);
        lenient().when(order.getId()).thenReturn(Order.OrderIdentifier.of(id));
        lenient().when(order.getUserAccountIdentifier()).thenReturn(UserAccount.UserAccountIdentifier.of(cashier));
        lenient().when(order.getDateCreated()).thenReturn(date);
        lenient().when(order.getTotal()).thenReturn(Money.of(amount, "VND"));
        return order;
    }
}
