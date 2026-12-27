package com.stationery.store.order;

import com.stationery.store.inventory.ProductStockLock;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.stationery.store.inventory.InsufficientStockException;
import com.stationery.store.inventory.InventoryService;
import com.stationery.store.product.ProductService;
import java.util.List;
import java.util.Optional;
import org.javamoney.moneta.Money;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.salespointframework.catalog.Catalog;
import org.salespointframework.catalog.Product;
import org.salespointframework.order.Cart;
import org.salespointframework.order.Order;
import org.salespointframework.order.Order.OrderIdentifier;
import org.salespointframework.order.OrderManagement;
import org.salespointframework.order.OrderStatus;
import org.salespointframework.payment.Cash;
import org.salespointframework.quantity.Quantity;
import org.salespointframework.useraccount.Role;
import org.salespointframework.useraccount.UserAccount;
import org.salespointframework.useraccount.UserAccount.UserAccountIdentifier;
import org.salespointframework.useraccount.UserAccountManagement;
import org.springframework.data.domain.SliceImpl;

@ExtendWith(MockitoExtension.class)
class OrderServiceTest {

    @Mock
    private OrderManagement<Order> orderManagement;

    @Mock
    private Catalog<Product> catalog;

    @Mock
    private ProductService productService;

    @Mock
    private InventoryService inventoryService;

    @Mock
    private UserAccountManagement userAccountManagement;

    @Mock
    private OrderHistoryRepository history;

    private OrderService orderService;
    private Product pen;
    private Product notebook;
    private UserAccount staffUser;
    private UserAccount managerUser;

    @BeforeEach
    void setUp() {
        PaymentStrategyRegistry registry = new PaymentStrategyRegistry(
                List.of(new CashPaymentStrategy(), new BankTransferPaymentStrategy()));
        orderService = new OrderService(
                orderManagement, catalog, productService, inventoryService, registry, userAccountManagement, mock(ProductStockLock.class), history);

        pen = new Product("Bút bi TL-027", Money.of(5_000, "VND"));
        notebook = new Product("Vở 200 trang", Money.of(15_000, "VND"));

        staffUser = mock(UserAccount.class);
        org.mockito.Mockito.lenient().when(staffUser.getId()).thenReturn(UserAccountIdentifier.of("staff-1"));
        org.mockito.Mockito.lenient().when(staffUser.hasRole(Role.of("MANAGER"))).thenReturn(false);

        managerUser = mock(UserAccount.class);
        org.mockito.Mockito.lenient().when(managerUser.getId()).thenReturn(UserAccountIdentifier.of("manager-1"));
        org.mockito.Mockito.lenient().when(managerUser.hasRole(Role.of("MANAGER"))).thenReturn(true);
    }

    @Test
    void checkout_executesSavePayLockAndCompleteInOrder_andPreservesUnitPriceAtSaleTime() {
        Cart cart = new Cart();
        cart.addOrUpdateItem(pen, Quantity.of(2));
        cart.addOrUpdateItem(notebook, Quantity.of(1));

        when(catalog.findById(pen.getId())).thenReturn(Optional.of(pen));
        when(catalog.findById(notebook.getId())).thenReturn(Optional.of(notebook));
        when(productService.isAvailableForSale(pen.getId())).thenReturn(true);
        when(productService.isAvailableForSale(notebook.getId())).thenReturn(true);
        when(orderManagement.save(any(Order.class))).thenAnswer(inv -> inv.getArgument(0));
        when(orderManagement.payOrder(any(Order.class))).thenReturn(true);

        Order order = orderService.checkout(cart, staffUser, CashPaymentStrategy.CODE);

        InOrder sequence = inOrder(orderManagement, inventoryService);
        sequence.verify(orderManagement).save(order);
        sequence.verify(orderManagement).payOrder(order);
        sequence.verify(inventoryService).lockAndVerifyOrderStock(order);
        sequence.verify(orderManagement).completeOrder(order);

        assertThat(order.getTotal()).isEqualTo(Money.of(25_000, "VND"));
        assertThat(order.getPaymentMethod()).isEqualTo(Cash.CASH);

        // Simulate later catalog price change: order line snapshot must retain original sale price (Rule 8).
        pen.setPrice(Money.of(9_000, "VND"));
        List<OrderLineView> lines = orderService.toLineViews(order);
        assertThat(lines)
                .filteredOn(line -> line.productId().equals(pen.getId()))
                .singleElement()
                .satisfies(line -> {
                    assertThat(line.quantity()).isEqualTo(2L);
                    assertThat(line.unitPrice()).isEqualTo(Money.of(5_000, "VND"));
                    assertThat(line.lineTotal()).isEqualTo(Money.of(10_000, "VND"));
                });
    }

    @Test
    void checkout_rejectsEmptyCartWithoutTouchingOrderOrInventory() {
        assertThatThrownBy(() -> orderService.checkout(new Cart(), staffUser, CashPaymentStrategy.CODE))
                .isInstanceOf(EmptyCartException.class);

        verify(orderManagement, never()).save(any());
        verify(inventoryService, never()).lockAndVerifyOrderStock(any());
    }

    @Test
    void checkout_rejectsDiscontinuedProductWithoutSavingOrder() {
        Cart cart = new Cart();
        cart.addOrUpdateItem(pen, Quantity.of(1));
        when(catalog.findById(pen.getId())).thenReturn(Optional.of(pen));
        when(productService.isAvailableForSale(pen.getId())).thenReturn(false);

        assertThatThrownBy(() -> orderService.checkout(cart, staffUser, CashPaymentStrategy.CODE))
                .isInstanceOf(ProductDiscontinuedException.class);

        verify(orderManagement, never()).save(any());
        verify(orderManagement, never()).completeOrder(any());
    }

    @Test
    void checkout_abortsBeforeCompleteOrderWhenStockIsInsufficient() {
        Cart cart = new Cart();
        cart.addOrUpdateItem(pen, Quantity.of(10));
        when(catalog.findById(pen.getId())).thenReturn(Optional.of(pen));
        when(productService.isAvailableForSale(pen.getId())).thenReturn(true);
        when(orderManagement.save(any(Order.class))).thenAnswer(inv -> inv.getArgument(0));
        when(orderManagement.payOrder(any(Order.class))).thenReturn(true);
        doThrow(new InsufficientStockException(pen.getId(), 10L, 3L))
                .when(inventoryService).lockAndVerifyOrderStock(any(Order.class));

        assertThatThrownBy(() -> orderService.checkout(cart, staffUser, CashPaymentStrategy.CODE))
                .isInstanceOf(InsufficientStockException.class);

        verify(orderManagement, never()).completeOrder(any());
    }

    @Test
    void checkout_abortsBeforeLockAndCompleteWhenPaymentFails() {
        Cart cart = new Cart();
        cart.addOrUpdateItem(pen, Quantity.of(2));
        when(catalog.findById(pen.getId())).thenReturn(Optional.of(pen));
        when(productService.isAvailableForSale(pen.getId())).thenReturn(true);
        when(orderManagement.save(any(Order.class))).thenAnswer(inv -> inv.getArgument(0));
        when(orderManagement.payOrder(any(Order.class))).thenReturn(false);

        assertThatThrownBy(() -> orderService.checkout(cart, staffUser, BankTransferPaymentStrategy.CODE))
                .isInstanceOf(PaymentFailedException.class);

        verify(inventoryService, never()).lockAndVerifyOrderStock(any());
        verify(orderManagement, never()).completeOrder(any());
    }

    @Test
    void findOrdersFor_returnsAllCompletedOrdersForManagerAndOwnOrdersForStaff() {
        Order staffOrder = new Order(staffUser.getId(), Cash.CASH);
        Order otherOrder = new Order(UserAccountIdentifier.of("staff-2"), Cash.CASH);

        when(history.findByOrderStatus(eq(OrderStatus.COMPLETED), any())).thenReturn(new SliceImpl<>(List.of(staffOrder, otherOrder)));
        when(history.findByOrderStatusAndUserAccountIdentifier(eq(OrderStatus.COMPLETED), eq(staffOrder.getUserAccountIdentifier()), any())).thenReturn(new SliceImpl<>(List.of(staffOrder)));

        assertThat(orderService.findOrdersFor(managerUser, 0).getContent()).containsExactlyInAnyOrder(staffOrder, otherOrder);
        assertThat(orderService.findOrdersFor(staffUser, 0).getContent()).containsExactly(staffOrder);
    }

    @Test
    void getOrderFor_deniesStaffAccessingAnotherUsersOrder_butAllowsManager() {
        Order otherOrder = org.mockito.Mockito.spy(new Order(UserAccountIdentifier.of("staff-2"), Cash.CASH));
        var id = OrderIdentifier.of("other-order");
        when(otherOrder.isCompleted()).thenReturn(true);
        when(orderManagement.get(id)).thenReturn(Optional.of(otherOrder));

        assertThatThrownBy(() -> orderService.getOrderFor(id, staffUser))
                .isInstanceOf(OrderAccessDeniedException.class);
        assertThat(orderService.getOrderFor(id, managerUser)).isSameAs(otherOrder);
    }
    @Test
    void checkout_rejectsNonPositiveProductPriceWithDomainExceptionWithoutSavingOrder() {
        Product invalidPriced = new Product("Bút lỗi giá", Money.of(0, "VND"));
        Cart cart = new Cart();
        cart.addOrUpdateItem(invalidPriced, Quantity.of(1));

        when(catalog.findById(invalidPriced.getId())).thenReturn(Optional.of(invalidPriced));
        when(productService.isAvailableForSale(invalidPriced.getId())).thenReturn(true);

        assertThatThrownBy(() -> orderService.checkout(cart, staffUser, CashPaymentStrategy.CODE))
                .isInstanceOf(InvalidProductPriceException.class)
                .hasMessageContaining("chưa hợp lệ");

        verify(orderManagement, never()).save(any());
        verify(inventoryService, never()).lockAndVerifyOrderStock(any());
        verify(orderManagement, never()).completeOrder(any());
    }
    @Test
    void formatPaymentMethod_resolvesDisplayLabelsThroughPaymentStrategyRegistry() {
        Order cashOrder = new Order(staffUser.getId(), Cash.CASH);
        Order bankOrder = new Order(staffUser.getId(), BankTransferPayment.INSTANCE);

        assertThat(orderService.formatPaymentMethod(cashOrder)).isEqualTo("Tiền mặt");
        assertThat(orderService.formatPaymentMethod(bankOrder)).isEqualTo("Chuyển khoản ngân hàng (mô phỏng)");
    }
}