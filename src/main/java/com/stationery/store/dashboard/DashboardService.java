package com.stationery.store.dashboard;

import com.stationery.store.inventory.InventoryService;
import com.stationery.store.inventory.StockAlertService;
import com.stationery.store.product.ProductService;
import com.stationery.store.order.OrderHistoryRepository;
import java.util.Comparator;
import java.util.Objects;
import java.util.stream.Collectors;
import javax.money.MonetaryAmount;
import org.javamoney.moneta.Money;
import org.salespointframework.order.Order;
import org.salespointframework.order.OrderStatus;
import org.salespointframework.time.BusinessTime;
import org.salespointframework.useraccount.Role;
import org.salespointframework.useraccount.UserAccount;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class DashboardService {

    private final OrderHistoryRepository orders;
    private final InventoryService inventory;
    private final ProductService products;
    private final BusinessTime businessTime;
    private final StockAlertService stockAlerts;

    public DashboardService(OrderHistoryRepository orders, InventoryService inventory,
            ProductService products, BusinessTime businessTime, StockAlertService stockAlerts) {
        this.orders = orders;
        this.inventory = inventory;
        this.products = products;
        this.businessTime = businessTime;
        this.stockAlerts = stockAlerts;
    }

    public DashboardView overviewFor(UserAccount user) {
        Objects.requireNonNull(user, "user must not be null");
        boolean manager = user.hasRole(Role.of("MANAGER"));
        var today = businessTime.getTime().toLocalDate();
        var start = today.atStartOfDay();
        var end = today.plusDays(1).atStartOfDay();
        var completed = OrderStatus.COMPLETED;
        var recentPage = PageRequest.of(0, 5, Sort.by(
                Sort.Order.desc("dateCreated"), Sort.Order.desc("orderIdentifier")));
        var todaysOrders = manager
                ? orders.findByOrderStatusAndDateCreatedGreaterThanEqualAndDateCreatedLessThan(completed, start, end)
                : orders.findByOrderStatusAndUserAccountIdentifierAndDateCreatedGreaterThanEqualAndDateCreatedLessThan(
                        completed, user.getId(), start, end);
        var recent = manager ? orders.findByOrderStatus(completed, recentPage)
                : orders.findByOrderStatusAndUserAccountIdentifier(completed, user.getId(), recentPage);
        MonetaryAmount salesToday = todaysOrders.stream()
                .map(Order::getTotal)
                .reduce(Money.of(0, "VND"), MonetaryAmount::add);

        var productViews = products.search("");
        var items = inventory.findAllItems().toList();
        var activeProductIds = productViews.stream()
                .filter(view -> view.details().isActive())
                .map(view -> view.product().getId())
                .collect(Collectors.toSet());
        var outOfStock = items.stream()
                .filter(item -> activeProductIds.contains(item.getProduct().getId()))
                .filter(item -> !item.getQuantity().isPositive())
                .map(item -> new DashboardView.StockNotice(
                        item.getProduct().getId().toString(), item.getProduct().getName()))
                .sorted(Comparator.comparing(DashboardView.StockNotice::name))
                .toList();
        var recentOrders = recent.stream()
                .map(order -> new DashboardView.RecentOrder(
                        order.getId().toString(), order.getDateCreated(), order.getTotal()))
                .toList();
        return new DashboardView(manager, today, todaysOrders.size(), salesToday,
                activeProductIds.size(), outOfStock.size(), recentOrders, outOfStock.stream().limit(5).toList(),
                stockAlerts.from(items, productViews));
    }
}
