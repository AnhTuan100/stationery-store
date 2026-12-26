package com.stationery.store.order;

import java.time.LocalDateTime;
import java.util.List;
import org.salespointframework.order.Order;
import org.salespointframework.order.Order.OrderIdentifier;
import org.salespointframework.order.OrderStatus;
import org.salespointframework.useraccount.UserAccount.UserAccountIdentifier;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.repository.Repository;

public interface OrderHistoryRepository extends Repository<Order, OrderIdentifier> {

    Slice<Order> findByOrderStatus(OrderStatus status, Pageable pageable);

    Slice<Order> findByUserAccountIdentifier(UserAccountIdentifier owner, Pageable pageable);
    Slice<Order> findByOrderStatusAndUserAccountIdentifier(
            OrderStatus status, UserAccountIdentifier owner, Pageable pageable);

    List<Order> findByOrderStatusAndDateCreatedGreaterThanEqualAndDateCreatedLessThan(
            OrderStatus status, LocalDateTime start, LocalDateTime end);

    List<Order> findByOrderStatusAndUserAccountIdentifierAndDateCreatedGreaterThanEqualAndDateCreatedLessThan(
            OrderStatus status, UserAccountIdentifier owner, LocalDateTime start, LocalDateTime end);
}
