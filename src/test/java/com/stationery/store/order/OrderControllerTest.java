package com.stationery.store.order;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import java.util.List;
import java.util.Optional;
import org.javamoney.moneta.Money;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.salespointframework.catalog.Product;
import org.salespointframework.order.Order;
import org.salespointframework.payment.Cash;
import org.salespointframework.quantity.Quantity;
import org.salespointframework.useraccount.Role;
import org.salespointframework.useraccount.UserAccount;
import org.salespointframework.useraccount.UserAccount.UserAccountIdentifier;
import org.salespointframework.useraccount.web.LoggedIn;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.MethodParameter;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

@WebMvcTest(controllers = OrderController.class)
@AutoConfigureMockMvc(addFilters = false)
@ContextConfiguration(classes = {OrderController.class, OrderControllerTest.MvcConfig.class})
class OrderControllerTest {

    private static UserAccount currentLoggedInUser;

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private OrderService orderService;

    private Product pen;
    private Order sampleOrder;

    @BeforeEach
    void setUp() {
        pen = new Product("Bút bi TL-027", Money.of(5_000, "VND"));
        sampleOrder = new Order(UserAccountIdentifier.of("staff-1"), Cash.CASH);
        sampleOrder.addOrderLine(pen, Quantity.of(2));
        sampleOrder.addChargeLine(Money.of(0, "VND"), OrderService.ZERO_CHARGE_DESCRIPTION);
    }

    @AfterEach
    void clearAuth() {
        currentLoggedInUser = null;
        SecurityContextHolder.clearContext();
    }

    @Test
    void listOrders_rendersOwnOrdersForStaff() throws Exception {
        UserAccount staff = mockUser("staff-1", false);
        authenticate("STAFF", staff);
        when(orderService.findOrdersFor(staff, 0)).thenReturn(new org.springframework.data.domain.SliceImpl<>(List.of(sampleOrder)));
        when(orderService.resolveCashierName(sampleOrder)).thenReturn("nhu_staff");

        mvc.perform(get("/orders"))
                .andExpect(status().isOk())
                .andExpect(view().name("order/list"))
                .andExpect(content().string(containsString("Các đơn hàng đã hoàn tất do bạn tạo.")))
                .andExpect(content().string(containsString("nhu_staff")));
    }

    @Test
    void listOrders_rendersAllStoreOrdersForManager() throws Exception {
        UserAccount manager = mockUser("manager-1", true);
        authenticate("MANAGER", manager);
        when(orderService.findOrdersFor(manager, 0)).thenReturn(new org.springframework.data.domain.SliceImpl<>(List.of(sampleOrder)));
        when(orderService.resolveCashierName(sampleOrder)).thenReturn("nhu_staff");

        mvc.perform(get("/orders"))
                .andExpect(status().isOk())
                .andExpect(view().name("order/list"))
                .andExpect(content().string(containsString("Tất cả đơn hàng đã hoàn tất của cửa hàng.")));
    }

    @Test
    void viewOrder_rendersOrderDetailWithUnitPriceAtSaleTime() throws Exception {
        UserAccount staff = mockUser("staff-1", false);
        authenticate("STAFF", staff);
        when(orderService.getOrderFor(sampleOrder.getId(), staff)).thenReturn(sampleOrder);
        when(orderService.toLineViews(sampleOrder)).thenReturn(List.of(
                new OrderLineView(pen.getId(), pen.getName(), 2L, Money.of(5_000, "VND"), Money.of(10_000, "VND"))));
        when(orderService.resolveCashierName(sampleOrder)).thenReturn("nhu_staff");

        mvc.perform(get("/orders/" + sampleOrder.getId()))
                .andExpect(status().isOk())
                .andExpect(view().name("order/detail"))
                .andExpect(content().string(containsString("Bút bi TL-027")))
                .andExpect(content().string(containsString("5.000")));
    }

    @Test
    void viewOrder_returnsForbiddenWhenStaffAccessesAnotherUsersOrder() throws Exception {
        UserAccount staff = mockUser("staff-2", false);
        authenticate("STAFF", staff);
        when(orderService.getOrderFor(sampleOrder.getId(), staff)).thenThrow(new OrderAccessDeniedException());

        mvc.perform(get("/orders/" + sampleOrder.getId()))
                .andExpect(status().isForbidden());
    }

    @Test
    void unauthenticatedUser_isDeniedFromViewingOrders() {
        SecurityContextHolder.clearContext();
        assertThatThrownBy(() -> mvc.perform(get("/orders")))
                .hasCauseInstanceOf(AuthenticationCredentialsNotFoundException.class);
    }
    @Test
    void listOrders_resolvesCashierNameOncePerDistinctAccountInRequest() throws Exception {
        UserAccount manager = mockUser("manager-1", true);
        authenticate("MANAGER", manager);
        Order secondOrder = new Order(UserAccountIdentifier.of("staff-1"), Cash.CASH);
        secondOrder.addOrderLine(pen, Quantity.of(1));
        secondOrder.addChargeLine(Money.of(0, "VND"), OrderService.ZERO_CHARGE_DESCRIPTION);

        when(orderService.findOrdersFor(manager, 0)).thenReturn(new org.springframework.data.domain.SliceImpl<>(List.of(sampleOrder, secondOrder)));
        when(orderService.resolveCashierName(any(Order.class))).thenReturn("nhu_staff");

        mvc.perform(get("/orders"))
                .andExpect(status().isOk())
                .andExpect(view().name("order/list"));

        verify(orderService, times(1)).resolveCashierName(any(Order.class));
    }
    private UserAccount mockUser(String id, boolean isManager) {
        UserAccount account = mock(UserAccount.class);
        org.mockito.Mockito.lenient().when(account.getId()).thenReturn(UserAccountIdentifier.of(id));
        org.mockito.Mockito.lenient().when(account.hasRole(Role.of("MANAGER"))).thenReturn(isManager);
        return account;
    }

    private void authenticate(String role, UserAccount account) {
        currentLoggedInUser = account;
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(role.toLowerCase(), "n/a",
                        List.of(new SimpleGrantedAuthority("ROLE_" + role))));
    }

    @Configuration
    @EnableMethodSecurity
    static class MvcConfig implements WebMvcConfigurer {
        @Override
        public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
            resolvers.add(new HandlerMethodArgumentResolver() {
                @Override
                public boolean supportsParameter(MethodParameter parameter) {
                    return parameter.hasParameterAnnotation(LoggedIn.class);
                }

                @Override
                public Object resolveArgument(
                        MethodParameter parameter,
                        ModelAndViewContainer mavContainer,
                        NativeWebRequest webRequest,
                        WebDataBinderFactory binderFactory) {
                    return Optional.ofNullable(currentLoggedInUser);
                }
            });
        }
    }
}