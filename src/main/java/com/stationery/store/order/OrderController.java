package com.stationery.store.order;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.salespointframework.useraccount.UserAccount.UserAccountIdentifier;
import org.salespointframework.order.Order;
import org.salespointframework.order.Order.OrderIdentifier;
import org.salespointframework.order.OrderStatus;
import org.salespointframework.payment.Cash;
import org.salespointframework.useraccount.Role;
import org.salespointframework.useraccount.UserAccount;
import org.salespointframework.useraccount.web.LoggedIn;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * Thin MVC controller for browsing order history and inspecting individual orders (FR-12).
 */
@Controller
@RequestMapping("/orders")
public class OrderController {

    private static final Role MANAGER_ROLE = Role.of("MANAGER");

    private final OrderService orderService;

    public OrderController(OrderService orderService) {
        this.orderService = Objects.requireNonNull(orderService, "orderService must not be null");
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('MANAGER', 'STAFF')")
    public String listOrders(@LoggedIn Optional<UserAccount> currentUser,
            @RequestParam(defaultValue = "0") int page, Model model) {
        UserAccount user = currentUser.orElseThrow(OrderAccessDeniedException::new);
        var orderPage = orderService.findOrdersFor(user, Math.clamp(page, 0, Integer.MAX_VALUE / 20));
        var orders = orderPage.getContent();

        Map<UserAccountIdentifier, String> usernameByAccountId = new LinkedHashMap<>();
        Map<String, String> cashierNames = new LinkedHashMap<>();
        Map<String, String> paymentLabels = new LinkedHashMap<>();
        Map<String, String> statusLabels = new LinkedHashMap<>();

        for (Order order : orders) {
            String key = order.getId().toString();
            String cashierName = usernameByAccountId.computeIfAbsent(
                    order.getUserAccountIdentifier(),
                    ignored -> orderService.resolveCashierName(order));
            cashierNames.put(key, cashierName);
            paymentLabels.put(key, formatPaymentMethod(order));
            statusLabels.put(key, formatOrderStatus(order.getOrderStatus()));
        }

        model.addAttribute("orders", orders);
        model.addAttribute("orderPage", orderPage);
        model.addAttribute("cashierNames", cashierNames);
        model.addAttribute("paymentLabels", paymentLabels);
        model.addAttribute("statusLabels", statusLabels);
        model.addAttribute("isManager", user.hasRole(MANAGER_ROLE));
        return "order/list";
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('MANAGER', 'STAFF')")
    public String viewOrder(
            @PathVariable String id,
            @LoggedIn Optional<UserAccount> currentUser,
            Model model) {
        UserAccount user = currentUser.orElseThrow(OrderAccessDeniedException::new);
        Order order = orderService.getOrderFor(OrderIdentifier.of(id.trim()), user);

        model.addAttribute("order", order);
        model.addAttribute("lines", orderService.toLineViews(order));
        model.addAttribute("cashierName", orderService.resolveCashierName(order));
        model.addAttribute("paymentLabel", formatPaymentMethod(order));
        model.addAttribute("statusLabel", formatOrderStatus(order.getOrderStatus()));
        return "order/detail";
    }

    private String formatPaymentMethod(Order order) {
        if (order.getPaymentMethod() == null) {
            return "-";
        }
        if (Cash.CASH.equals(order.getPaymentMethod())) {
            return "Tiền mặt";
        }
        if (order.getPaymentMethod() instanceof BankTransferPayment) {
            return "Chuyển khoản ngân hàng (mô phỏng)";
        }
        return order.getPaymentMethod().toString();
    }
    private String formatOrderStatus(OrderStatus status) {
        if (status == null) {
            return "-";
        }
        return switch (status) {
            case OPEN -> "Mở";
            case PAID -> "Đã thanh toán";
            case COMPLETED -> "Hoàn tất";
            default -> "Đã hủy";
        };
    }
}