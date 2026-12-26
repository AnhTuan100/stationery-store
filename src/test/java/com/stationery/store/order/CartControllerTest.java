package com.stationery.store.order;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import com.stationery.store.inventory.InsufficientStockException;
import com.stationery.store.inventory.InventoryService;
import com.stationery.store.product.ProductDetails;
import com.stationery.store.product.ProductService;
import com.stationery.store.product.ProductView;
import java.util.List;
import java.util.Optional;
import org.javamoney.moneta.Money;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.salespointframework.catalog.Product;
import org.salespointframework.order.Cart;
import org.salespointframework.order.Order;
import org.salespointframework.payment.Cash;
import org.salespointframework.quantity.Quantity;
import org.salespointframework.useraccount.UserAccount;
import org.salespointframework.useraccount.UserAccount.UserAccountIdentifier;
import org.salespointframework.useraccount.web.LoggedIn;
import org.springframework.core.MethodParameter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;
import org.salespointframework.inventory.UniqueInventoryItem;
import org.springframework.data.util.Streamable;

@ExtendWith(MockitoExtension.class)
class CartControllerTest {

    @Mock
    private CartService cartService;

    @Mock
    private OrderService orderService;

    @Mock
    private ProductService productService;

    @Mock
    private InventoryService inventoryService;

    private MockMvc mockMvc;
    private UserAccount staffUser;
    private Product pen;

    @BeforeEach
    void setUp() {
        staffUser = mock(UserAccount.class);
        org.mockito.Mockito.lenient().when(staffUser.getId()).thenReturn(UserAccountIdentifier.of("staff-1"));

        CartController controller = new CartController(cartService, orderService, productService, inventoryService);
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setCustomArgumentResolvers(new LoggedInUserResolver(Optional.of(staffUser)))
                .build();

        pen = new Product("Bút bi TL-027", Money.of(5_000, "VND"));
    }
    @Test
    void viewCart_rendersActiveProductsAndCartSummary() throws Exception {
        ProductDetails activeDetails = new ProductDetails(pen.getId(), "Thiên Long", "cây");
        when(productService.search("")).thenReturn(List.of(new ProductView(pen, activeDetails)));
        when(inventoryService.findAllItems())
                .thenReturn(Streamable.of(new UniqueInventoryItem(pen, Quantity.of(12))));
        when(cartService.calculateTotal(any(Cart.class))).thenReturn(Money.of(0, "VND"));
        when(orderService.getAvailablePaymentStrategies()).thenReturn(List.of(new CashPaymentStrategy()));

        mockMvc.perform(get("/cart"))
                .andExpect(status().isOk())
                .andExpect(view().name("order/cart"))
                .andExpect(model().attributeExists(
                        "products", "stockByProductId", "cartItems", "cartTotal", "paymentStrategies"));

        verify(inventoryService).findAllItems();
        verify(inventoryService, never()).getCurrentQuantity(any());
    }

    @Test
    void addItem_addsValidQuantityAndRedirectsWithSuccessMessage() throws Exception {
        mockMvc.perform(post("/cart/items")
                        .param("productId", pen.getId().toString())
                        .param("quantity", "3"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/cart"))
                .andExpect(flash().attributeExists("successMessage"));

        verify(cartService).addItem(any(Cart.class), eq(pen.getId()), eq(3L));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-2", "abc", ""})
    void addItem_rejectsInvalidQuantityWithoutCallingCartService(String badQuantity) throws Exception {
        mockMvc.perform(post("/cart/items")
                        .param("productId", pen.getId().toString())
                        .param("quantity", badQuantity))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/cart"))
                .andExpect(flash().attributeExists("errorMessage"));

        verify(cartService, never()).addItem(any(), any(), anyLong());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "0", "-1", "1.5", "abc", "9223372036854775808"})
    void updateItem_rejectsInvalidInputAndPreservesSavedQuantity(String quantity) throws Exception {
        Cart cart = new Cart();
        var item = cart.addOrUpdateItem(pen, Quantity.of(2)).orElseThrow();

        mockMvc.perform(post("/cart/items/{id}/update", item.getId())
                        .sessionAttr("cart", cart).param("quantity", quantity))
                .andExpect(redirectedUrl("/cart/view"))
                .andExpect(flash().attribute("quantityErrorItemId", item.getId()))
                .andExpect(flash().attributeExists("errorMessage"));

        verify(cartService, never()).updateItemQuantity(any(), any(), anyLong());
        org.assertj.core.api.Assertions.assertThat(cart.getItem(item.getId()).orElseThrow().getQuantity())
                .isEqualTo(Quantity.of(2));
    }

    @Test
    void updateItem_returnsLineErrorWhenRequestedQuantityExceedsStock() throws Exception {
        Cart cart = new Cart();
        var item = cart.addOrUpdateItem(pen, Quantity.of(2)).orElseThrow();
        when(cartService.updateItemQuantity(cart, item.getId(), 50))
                .thenThrow(new InsufficientStockException(pen.getId(), 50, 4));

        mockMvc.perform(post("/cart/items/{id}/update", item.getId())
                        .sessionAttr("cart", cart).param("quantity", "50"))
                .andExpect(redirectedUrl("/cart/view"))
                .andExpect(flash().attribute("quantityErrorItemId", item.getId()))
                .andExpect(flash().attribute("errorMessage", "Không đủ tồn kho: yêu cầu 50 nhưng chỉ còn 4."));
        org.assertj.core.api.Assertions.assertThat(item.getQuantity()).isEqualTo(Quantity.of(2));
    }

    @Test
    void checkout_clearsCartAndRedirectsToOrderDetailWhenSuccessful() throws Exception {
        Cart cart = new Cart();
        cart.addOrUpdateItem(pen, Quantity.of(2));
        Order completed = new Order(staffUser.getId(), Cash.CASH);

        when(orderService.checkout(cart, staffUser, CashPaymentStrategy.CODE)).thenReturn(completed);

        mockMvc.perform(post("/cart/checkout")
                        .sessionAttr("cart", cart)
                        .param("paymentMethodCode", CashPaymentStrategy.CODE))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/orders/" + completed.getId()))
                .andExpect(flash().attributeExists("successMessage"));

        verify(cartService).clear(cart);
    }

    @Test
    void checkout_keepsCartIntactAndFlashesErrorWhenStockIsInsufficient() throws Exception {
        Cart cart = new Cart();
        cart.addOrUpdateItem(pen, Quantity.of(10));

        when(orderService.checkout(cart, staffUser, CashPaymentStrategy.CODE))
                .thenThrow(new InsufficientStockException(pen.getId(), 10L, 4L));

        mockMvc.perform(post("/cart/checkout")
                        .sessionAttr("cart", cart)
                        .param("paymentMethodCode", CashPaymentStrategy.CODE))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/cart/view"))
                .andExpect(flash().attributeExists("errorMessage"));

        verify(cartService, never()).clear(any());
    }

    private record LoggedInUserResolver(Optional<UserAccount> user) implements HandlerMethodArgumentResolver {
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
            return user;
        }
    }
}
