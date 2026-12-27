package com.stationery.store.order;

import com.stationery.store.inventory.InvalidQuantityException;
import com.stationery.store.inventory.InventoryService;
import com.stationery.store.inventory.ProductStockLock;
import com.stationery.store.product.ProductNotFoundException;
import com.stationery.store.product.ProductService;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import javax.money.MonetaryAmount;
import org.javamoney.moneta.Money;
import org.salespointframework.catalog.Catalog;
import org.salespointframework.catalog.Product;
import org.salespointframework.catalog.Product.ProductIdentifier;
import org.salespointframework.order.Cart;
import org.salespointframework.order.CartItem;
import org.salespointframework.order.Order;
import org.salespointframework.order.Order.OrderIdentifier;
import org.salespointframework.order.OrderManagement;
import org.salespointframework.order.OrderStatus;
import org.salespointframework.quantity.Quantity;
import org.salespointframework.useraccount.Role;
import org.salespointframework.useraccount.UserAccount;
import org.salespointframework.useraccount.UserAccountManagement;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Slice;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Application service orchestrating sales checkout (FR-09, FR-10, FR-11)
 * and role-based order history lookup (FR-12) using Salespoint {@link OrderManagement}.
 */
@Service
@Transactional(readOnly = true)
public class OrderService {

    private static final Role MANAGER_ROLE = Role.of("MANAGER");
    private static final MonetaryAmount ZERO_VND = Money.of(0, "VND");
    static final String ZERO_CHARGE_DESCRIPTION = "Phí dịch vụ tại quầy";

    private final OrderHistoryRepository history;
    private final OrderManagement<Order> orderManagement;
    private final ProductStockLock productStockLock;
    private final Catalog<Product> catalog;
    private final ProductService productService;
    private final InventoryService inventoryService;
    private final PaymentStrategyRegistry paymentStrategyRegistry;
    private final UserAccountManagement userAccountManagement;

    public OrderService(
            OrderManagement<Order> orderManagement,
            Catalog<Product> catalog,
            ProductService productService,
            InventoryService inventoryService,
            PaymentStrategyRegistry paymentStrategyRegistry,
            UserAccountManagement userAccountManagement, ProductStockLock productStockLock,
            OrderHistoryRepository history) {
        this.history = Objects.requireNonNull(history);
        this.productStockLock = Objects.requireNonNull(productStockLock);
        this.orderManagement = Objects.requireNonNull(orderManagement, "orderManagement must not be null");
        this.catalog = Objects.requireNonNull(catalog, "catalog must not be null");
        this.productService = Objects.requireNonNull(productService, "productService must not be null");
        this.inventoryService = Objects.requireNonNull(inventoryService, "inventoryService must not be null");
        this.paymentStrategyRegistry = Objects.requireNonNull(
                paymentStrategyRegistry, "paymentStrategyRegistry must not be null");
        this.userAccountManagement = Objects.requireNonNull(
                userAccountManagement, "userAccountManagement must not be null");
    }

    /**
     * Completes a sales transaction inside a single database transaction:
     * <ol>
     *   <li>Locks products in identifier order, then validates current prices and active status.</li>
     *   <li>Creates and saves a Salespoint {@link Order} ({@code OPEN}).</li>
     *   <li>Executes simulated payment via {@link SimulatedPaymentStrategy} and calls {@code payOrder} ({@code PAID}).</li>
     *   <li>Acquires pessimistic locks and verifies stock via {@link InventoryService#lockAndVerifyOrderStock(Order)}.</li>
     *   <li>Calls {@code completeOrder} ({@code COMPLETED}), letting Salespoint's built-in listener deduct stock once.</li>
     * </ol>
     * Any validation, payment, or stock failure throws a runtime exception and rolls back the entire transaction,
     * ensuring neither an invalid order is persisted nor inventory is reduced.
     */
    @Transactional
    public Order checkout(Cart cart, UserAccount cashier, String paymentMethodCode) {
        if (cart == null || cart.isEmpty()) {
            throw new EmptyCartException();
        }
        Objects.requireNonNull(cashier, "cashier must not be null");

        SimulatedPaymentStrategy paymentStrategy = paymentStrategyRegistry.resolve(paymentMethodCode);
        Order order = new Order(cashier.getId(), paymentStrategy.createPaymentMethod());

        var productIds = new ArrayList<ProductIdentifier>();
        for (CartItem item : cart) {
            productIds.add(item.getProduct().getId());
        }
        productStockLock.lockProductsInOrder(productIds);

        var refreshedCart = new Cart();
        boolean priceChanged = false;
        for (CartItem item : cart) {
            long quantity = item.getQuantity().getAmount().longValueExact();
            if (quantity <= 0) {
                throw new InvalidQuantityException("Số lượng sản phẩm trong giỏ phải là số nguyên dương: " + quantity);
            }

            ProductIdentifier productId = item.getProduct().getId();
            Product freshProduct = catalog.findById(productId)
                    .orElseThrow(ProductNotFoundException::new);
            if (!productService.isAvailableForSale(productId)) {
                throw new ProductDiscontinuedException(productId, freshProduct.getName());
            }
            if (freshProduct.getPrice() == null || !freshProduct.getPrice().isPositive()) {
                throw new InvalidProductPriceException(productId, freshProduct.getName());
            }

            // OrderLine captures productName and price snapshot at the time of sale.
            var saleQuantity = Quantity.of(quantity);
            order.addOrderLine(freshProduct, saleQuantity);
            refreshedCart.addOrUpdateItem(freshProduct, saleQuantity);
            priceChanged |= !item.getPrice().isEqualTo(freshProduct.getPrice().multiply(quantity));
        }

        if (priceChanged) {
            cart.clear();
            refreshedCart.forEach(item -> cart.addOrUpdateItem(item.getProduct(), item.getQuantity()));
            throw new CartPriceChangedException();
        }

        // Prevent Currency mismatch (VND vs Salespoint's default EUR 0 empty ChargeLines total)
        // when Order.getTotal() is invoked during payOrder().
        order.addChargeLine(ZERO_VND, ZERO_CHARGE_DESCRIPTION);

        MonetaryAmount serverTotal = order.getTotal();
        order = orderManagement.save(order);

        if (!paymentStrategy.processPayment(serverTotal) || !orderManagement.payOrder(order)) {
            throw new PaymentFailedException("Thanh toán mô phỏng thất bại. Giao dịch đã được hủy.");
        }

        inventoryService.lockAndVerifyOrderStock(order);
        orderManagement.completeOrder(order);
        return order;
    }

    /**
     * Lists orders visible to the authenticated user (FR-12):
     * managers view all completed store orders; staff view only their own orders.
     */
    public Slice<Order> findOrdersFor(UserAccount currentUser, int page) {
        Objects.requireNonNull(currentUser, "currentUser must not be null");
        var pageable = PageRequest.of(page, 20, Sort.by(
                Sort.Order.desc("dateCreated"), Sort.Order.desc("orderIdentifier")));
        var orders = currentUser.hasRole(MANAGER_ROLE)
                ? history.findByOrderStatus(OrderStatus.COMPLETED, pageable)
                : history.findByOrderStatusAndUserAccountIdentifier(OrderStatus.COMPLETED, currentUser.getId(), pageable);
        return orders.map(this::initializeCollections);
    }

    /**
     * Loads a single order after verifying server-side role ownership (FR-12, NFR-03).
     */
    public Order getOrderFor(OrderIdentifier orderId, UserAccount currentUser) {
        Objects.requireNonNull(orderId, "orderId must not be null");
        Objects.requireNonNull(currentUser, "currentUser must not be null");

        Order order = orderManagement.get(orderId)
                .orElseThrow(OrderNotFoundException::new);

        boolean isManager = currentUser.hasRole(MANAGER_ROLE);
        boolean isOwner = order.getUserAccountIdentifier().equals(currentUser.getId());
        if (!isManager && !isOwner) {
            throw new OrderAccessDeniedException();
        }
        if (!order.isCompleted()) {
            throw new OrderNotFoundException();
        }
        return initializeCollections(order);
    }

    /**
     * Initializes lazy Salespoint order collections inside the active read-only transaction
     * because {@code spring.jpa.open-in-view} is disabled.
     */
    private Order initializeCollections(Order order) {
        order.getOrderLines().toList();
        order.getAllChargeLines().toList();
        return order;
    }

    /**
     * Converts Salespoint {@link org.salespointframework.order.OrderLine} entries into
     * view objects containing unit price and subtotal captured at the time of sale.
     */
    public List<OrderLineView> toLineViews(Order order) {
        Objects.requireNonNull(order, "order must not be null");
        return order.getOrderLines().stream()
                .map(OrderLineView::from)
                .toList();
    }

    /**
     * Resolves the username of the cashier who created the order for display in order history.
     */
    public String resolveCashierName(Order order) {
        Objects.requireNonNull(order, "order must not be null");
        return userAccountManagement.get(order.getUserAccountIdentifier())
                .map(UserAccount::getUsername)
                .orElse(order.getUserAccountIdentifier().toString());
    }

    /**
     * Returns all registered simulated payment strategies for rendering checkout options.
     */
    public List<SimulatedPaymentStrategy> getAvailablePaymentStrategies() {
        return paymentStrategyRegistry.getAvailableStrategies();
    }
    /**
     * Formats the display label of an order's payment method through {@link PaymentStrategyRegistry}.
     */
    public String formatPaymentMethod(Order order) {
        Objects.requireNonNull(order, "order must not be null");
        return paymentStrategyRegistry.formatDisplayName(order.getPaymentMethod());
    }
}