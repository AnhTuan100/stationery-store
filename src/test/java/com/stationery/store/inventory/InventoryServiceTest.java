package com.stationery.store.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.TypedQuery;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.hibernate.Locking;
import org.hibernate.jpa.HibernateHints;
import org.javamoney.moneta.Money;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.salespointframework.catalog.Product;
import org.salespointframework.catalog.Product.ProductIdentifier;
import org.salespointframework.inventory.UniqueInventory;
import org.salespointframework.inventory.UniqueInventoryItem;
import org.salespointframework.order.Order;
import org.salespointframework.payment.Cash;
import org.salespointframework.quantity.Quantity;
import org.salespointframework.time.BusinessTime;
import org.salespointframework.useraccount.UserAccount.UserAccountIdentifier;

@ExtendWith(MockitoExtension.class)
class InventoryServiceTest {

    @Mock
    private UniqueInventory<UniqueInventoryItem> uniqueInventory;

    @Mock
    private StockImportRecordRepository importRecordRepository;

    @Mock
    private BusinessTime businessTime;

    @Mock
    private ProductStockLock productStockLock;

    private InventoryService inventoryService;
    private Product notebook;
    private Product pen;

    @BeforeEach
    void setUp() {
        inventoryService = new InventoryService(
                uniqueInventory, importRecordRepository, businessTime, productStockLock);
        notebook = new Product("Vo 200 trang Thien Long", Money.of(15_000, "VND"));
        pen = new Product("But bi TL-027", Money.of(5_000, "VND"));
    }

    @Test
    void importStock_createsNewInventoryItemAndRecordsHistory_whenProductNotYetTracked() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 20, 9, 30);
        when(uniqueInventory.findByProduct(notebook)).thenReturn(Optional.empty());
        when(uniqueInventory.save(any(UniqueInventoryItem.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(importRecordRepository.save(any(StockImportRecord.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(businessTime.getTime()).thenReturn(now);

        StockImportRecord record = inventoryService.importStock(notebook, 20, "manager", "Nhap dot dau");

        ArgumentCaptor<UniqueInventoryItem> itemCaptor = ArgumentCaptor.forClass(UniqueInventoryItem.class);
        verify(uniqueInventory).save(itemCaptor.capture());
        assertThat(itemCaptor.getValue().getProduct()).isEqualTo(notebook);
        assertThat(itemCaptor.getValue().getQuantity()).isEqualTo(Quantity.of(20));

        assertThat(record.getProductId()).isEqualTo(notebook.getId().toString());
        assertThat(record.getProductName()).isEqualTo("Vo 200 trang Thien Long");
        assertThat(record.getQuantityAdded()).isEqualTo(20);
        assertThat(record.getStockBefore()).isZero();
        assertThat(record.getStockAfter()).isEqualTo(20);
        assertThat(record.getImportedBy()).isEqualTo("manager");
        assertThat(record.getNote()).isEqualTo("Nhap dot dau");
        assertThat(record.getImportedAt()).isEqualTo(now);
    }

    @Test
    void importStock_increasesExistingInventoryItemAndRecordsHistory_whenProductAlreadyTracked() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 20, 10, 0);
        UniqueInventoryItem existing = new UniqueInventoryItem(notebook, Quantity.of(10));
        when(uniqueInventory.findByProduct(notebook)).thenReturn(Optional.of(existing));
        when(uniqueInventory.save(any(UniqueInventoryItem.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(importRecordRepository.save(any(StockImportRecord.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(businessTime.getTime()).thenReturn(now);

        StockImportRecord record = inventoryService.importStock(notebook, 15, "manager", null);

        InOrder order = inOrder(productStockLock, uniqueInventory, importRecordRepository);
        order.verify(productStockLock).lockProduct(notebook.getId());
        order.verify(uniqueInventory).findByProduct(notebook);
        order.verify(uniqueInventory).save(existing);
        order.verify(importRecordRepository).save(any(StockImportRecord.class));

        assertThat(existing.getQuantity()).isEqualTo(Quantity.of(25));
        assertThat(record.getStockBefore()).isEqualTo(10);
        assertThat(record.getStockAfter()).isEqualTo(25);
        assertThat(record.getQuantityAdded()).isEqualTo(15);
        assertThat(record.getNote()).isNull();
    }

    @ParameterizedTest
    @ValueSource(longs = {0L, -1L, -50L})
    void importStock_rejectsNonPositiveQuantity_withoutMutatingInventoryOrHistory(long invalidAmount) {
        assertThatThrownBy(() -> inventoryService.importStock(notebook, invalidAmount, "manager", "invalid"))
                .isInstanceOf(InvalidQuantityException.class);

        verify(productStockLock, never()).lockProduct(any());
        verify(uniqueInventory, never()).save(any());
        verify(importRecordRepository, never()).save(any());
    }

    @Test
    @SuppressWarnings("unchecked")
    void jpaProductStockLock_locksDistinctProductsInDeterministicOrder() {
        EntityManager entityManager = org.mockito.Mockito.mock(EntityManager.class);
        TypedQuery<Product> query = org.mockito.Mockito.mock(TypedQuery.class, org.mockito.Mockito.RETURNS_SELF);
        when(entityManager.createQuery(
                "select product from Product product where product.id = :productId", Product.class))
                .thenReturn(query);
        JpaProductStockLock lock = new JpaProductStockLock(entityManager);

        ProductIdentifier idB = ProductIdentifier.of("prod-b");
        ProductIdentifier idA = ProductIdentifier.of("prod-a");

        lock.lockProductsInOrder(List.of(idB, idA, idB));

        InOrder order = inOrder(query);
        order.verify(query).setParameter("productId", idA);
        order.verify(query).getResultList();
        order.verify(query).setParameter("productId", idB);
        order.verify(query).getResultList();
        order.verifyNoMoreInteractions();
        verify(query, org.mockito.Mockito.times(2)).setLockMode(LockModeType.PESSIMISTIC_WRITE);
        verify(query, org.mockito.Mockito.times(2))
                .setHint(HibernateHints.HINT_FOLLOW_ON_STRATEGY, Locking.FollowOn.DISALLOW);
    }

    @Test
    void getCurrentQuantity_returnsQuantityNone_whenProductNotTracked() {
        when(uniqueInventory.findByProductIdentifier(notebook.getId())).thenReturn(Optional.empty());

        Quantity quantity = inventoryService.getCurrentQuantity(notebook.getId());

        assertThat(quantity).isEqualTo(Quantity.NONE);
    }

    @Test
    void hasSufficientStock_checksAvailableQuantityAccurately() {
        UniqueInventoryItem existing = new UniqueInventoryItem(pen, Quantity.of(5));
        when(uniqueInventory.findByProductIdentifier(pen.getId())).thenReturn(Optional.of(existing));
        when(uniqueInventory.findByProductIdentifier(notebook.getId())).thenReturn(Optional.empty());

        assertThat(inventoryService.hasSufficientStock(pen.getId(), 5)).isTrue();
        assertThat(inventoryService.hasSufficientStock(pen.getId(), 3)).isTrue();
        assertThat(inventoryService.hasSufficientStock(pen.getId(), 6)).isFalse();
        assertThat(inventoryService.hasSufficientStock(notebook.getId(), 1)).isFalse();

        assertThatThrownBy(() -> inventoryService.hasSufficientStock(pen.getId(), 0))
                .isInstanceOf(InvalidQuantityException.class);
    }

    @Test
    void verifyStockAvailability_succeedsWhenAllItemsHaveEnoughStock() {
        when(uniqueInventory.findByProductIdentifier(notebook.getId()))
                .thenReturn(Optional.of(new UniqueInventoryItem(notebook, Quantity.of(10))));
        when(uniqueInventory.findByProductIdentifier(pen.getId()))
                .thenReturn(Optional.of(new UniqueInventoryItem(pen, Quantity.of(5))));

        Map<ProductIdentifier, Long> requested = new LinkedHashMap<>();
        requested.put(notebook.getId(), 4L);
        requested.put(pen.getId(), 5L);

        inventoryService.verifyStockAvailability(requested);

        verify(uniqueInventory, never()).save(any());
    }

    @Test
    void verifyStockAvailability_throwsInsufficientStockException_withoutMutatingInventory() {
        when(uniqueInventory.findByProductIdentifier(notebook.getId()))
                .thenReturn(Optional.of(new UniqueInventoryItem(notebook, Quantity.of(10))));
        when(uniqueInventory.findByProductIdentifier(pen.getId()))
                .thenReturn(Optional.of(new UniqueInventoryItem(pen, Quantity.of(2))));

        Map<ProductIdentifier, Long> requested = new LinkedHashMap<>();
        requested.put(notebook.getId(), 3L);
        requested.put(pen.getId(), 5L);

        assertThatThrownBy(() -> inventoryService.verifyStockAvailability(requested))
                .isInstanceOf(InsufficientStockException.class)
                .satisfies(ex -> {
                    InsufficientStockException ise = (InsufficientStockException) ex;
                    assertThat(ise.getProductId()).isEqualTo(pen.getId());
                    assertThat(ise.getRequestedQuantity()).isEqualTo(5L);
                    assertThat(ise.getAvailableQuantity()).isEqualTo(2L);
                });

        verify(uniqueInventory, never()).save(any());
    }

    @Test
    void verifyOrderStock_succeedsWhenSalespointOrderLinesFitAvailableStock() {
        when(uniqueInventory.findByProductIdentifier(notebook.getId()))
                .thenReturn(Optional.of(new UniqueInventoryItem(notebook, Quantity.of(10))));
        when(uniqueInventory.findByProductIdentifier(pen.getId()))
                .thenReturn(Optional.of(new UniqueInventoryItem(pen, Quantity.of(5))));

        Order order = new Order(UserAccountIdentifier.of("staff-1"), Cash.CASH);
        order.addOrderLine(notebook, Quantity.of(4));
        order.addOrderLine(pen, Quantity.of(5));

        inventoryService.verifyOrderStock(order);

        verify(uniqueInventory, never()).save(any());
    }

    @Test
    void verifyOrderStock_aggregatesDuplicateProductLinesAndRejectsCumulativeShortage() {
        when(uniqueInventory.findByProductIdentifier(pen.getId()))
                .thenReturn(Optional.of(new UniqueInventoryItem(pen, Quantity.of(5))));

        Order order = new Order(UserAccountIdentifier.of("staff-1"), Cash.CASH);
        order.addOrderLine(pen, Quantity.of(3));
        order.addOrderLine(pen, Quantity.of(4));

        assertThatThrownBy(() -> inventoryService.verifyOrderStock(order))
                .isInstanceOf(InsufficientStockException.class)
                .satisfies(ex -> {
                    InsufficientStockException ise = (InsufficientStockException) ex;
                    assertThat(ise.getProductId()).isEqualTo(pen.getId());
                    assertThat(ise.getRequestedQuantity()).isEqualTo(7L);
                    assertThat(ise.getAvailableQuantity()).isEqualTo(5L);
                });

        verify(uniqueInventory, never()).save(any());
    }

    @Test
    void lockAndVerifyOrderStock_acquiresOrderedLocksBeforeCheckingStock() {
        when(uniqueInventory.findByProductIdentifier(notebook.getId()))
                .thenReturn(Optional.of(new UniqueInventoryItem(notebook, Quantity.of(10))));
        when(uniqueInventory.findByProductIdentifier(pen.getId()))
                .thenReturn(Optional.of(new UniqueInventoryItem(pen, Quantity.of(5))));

        Order order = new Order(UserAccountIdentifier.of("staff-1"), Cash.CASH);
        order.addOrderLine(notebook, Quantity.of(2));
        order.addOrderLine(pen, Quantity.of(1));

        inventoryService.lockAndVerifyOrderStock(order);

        InOrder inOrder = inOrder(productStockLock, uniqueInventory);
        inOrder.verify(productStockLock).lockProductsInOrder(any());
        inOrder.verify(uniqueInventory).findByProductIdentifier(notebook.getId());
        inOrder.verify(uniqueInventory).findByProductIdentifier(pen.getId());
        verify(uniqueInventory, never()).save(any());
    }

    @Test
    void importStock_rejectsOverlongNoteBeforeAnyStockMutation() {
        assertThatThrownBy(() -> inventoryService.importStock(notebook, 1, "manager", "x".repeat(501)))
                .isInstanceOf(IllegalArgumentException.class);
        org.mockito.Mockito.verifyNoInteractions(productStockLock, uniqueInventory, importRecordRepository);
    }

    @Test
    void importStock_rejectsWholeUnitOverflowWithoutChangingExistingItem() {
        UniqueInventoryItem existing = new UniqueInventoryItem(notebook, Quantity.of(1));
        when(uniqueInventory.findByProduct(notebook)).thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> inventoryService.importStock(notebook, Long.MAX_VALUE, "manager", null))
                .isInstanceOf(InvalidQuantityException.class);

        assertThat(existing.getQuantity()).isEqualTo(Quantity.of(1));
        verify(uniqueInventory, never()).save(any());
        verify(importRecordRepository, never()).save(any());
    }
}
