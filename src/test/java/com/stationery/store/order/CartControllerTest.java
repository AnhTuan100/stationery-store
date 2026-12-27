package com.stationery.store.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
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
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.javamoney.moneta.Money;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.salespointframework.catalog.Product;
import org.salespointframework.inventory.UniqueInventoryItem;
import org.salespointframework.order.Cart;
import org.salespointframework.order.Order;
import org.salespointframework.payment.Cash;
import org.salespointframework.quantity.Quantity;
import org.salespointframework.useraccount.UserAccount;
import org.salespointframework.useraccount.UserAccount.UserAccountIdentifier;
import org.salespointframework.useraccount.web.LoggedIn;
import org.springframework.core.MethodParameter;
import org.springframework.data.util.Streamable;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;
import java.util.Set;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;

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
                        "products", "stockByProductId", "cartItems", "cartTotal",
                        "paymentStrategies", "checkoutToken"));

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
        assertThat(cart.getItem(item.getId()).orElseThrow().getQuantity())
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
        assertThat(item.getQuantity()).isEqualTo(Quantity.of(2));
    }

    @Test
    void checkout_clearsCartAndRedirectsToOrderDetailWhenSuccessful() throws Exception {
        Cart cart = new Cart();
        cart.addOrUpdateItem(pen, Quantity.of(2));
        CartCheckoutState state = new CartCheckoutState();
        Order completed = new Order(staffUser.getId(), Cash.CASH);

        when(orderService.checkout(cart, staffUser, CashPaymentStrategy.CODE)).thenReturn(completed);

        mockMvc.perform(post("/cart/checkout")
                        .sessionAttr("cart", cart)
                        .sessionAttr("cartCheckoutState", state)
                        .param("paymentMethodCode", CashPaymentStrategy.CODE)
                        .param("checkoutToken", state.getCurrentToken()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/orders/" + completed.getId()))
                .andExpect(flash().attributeExists("successMessage"));

        verify(cartService).clear(cart);
    }

    @Test
    void checkout_keepsCartIntactAndFlashesErrorWhenStockIsInsufficient() throws Exception {
        Cart cart = new Cart();
        cart.addOrUpdateItem(pen, Quantity.of(10));
        CartCheckoutState state = new CartCheckoutState();

        when(orderService.checkout(cart, staffUser, CashPaymentStrategy.CODE))
                .thenThrow(new InsufficientStockException(pen.getId(), 10L, 4L));

        mockMvc.perform(post("/cart/checkout")
                        .sessionAttr("cart", cart)
                        .sessionAttr("cartCheckoutState", state)
                        .param("paymentMethodCode", CashPaymentStrategy.CODE)
                        .param("checkoutToken", state.getCurrentToken()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/cart/view"))
                .andExpect(flash().attributeExists("errorMessage"));

        verify(cartService, never()).clear(any());
    }

    @Test
    void checkout_keepsCartIntactAndFlashesErrorWhenProductPriceIsInvalid() throws Exception {
        Cart cart = new Cart();
        cart.addOrUpdateItem(pen, Quantity.of(2));
        CartCheckoutState state = new CartCheckoutState();

        when(orderService.checkout(cart, staffUser, CashPaymentStrategy.CODE))
                .thenThrow(new InvalidProductPriceException(pen.getId(), pen.getName()));

        mockMvc.perform(post("/cart/checkout")
                        .sessionAttr("cart", cart)
                        .sessionAttr("cartCheckoutState", state)
                        .param("paymentMethodCode", CashPaymentStrategy.CODE)
                        .param("checkoutToken", state.getCurrentToken()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/cart/view"))
                .andExpect(flash().attribute("errorMessage",
                        "Giá sản phẩm \"Bút bi TL-027\" chưa hợp lệ, vui lòng liên hệ quản lý."));

        verify(cartService, never()).clear(any());
    }

    @Test
    void checkout_concurrentDuplicateSubmissionsForSameCartOnlyCreateOneOrder() throws Exception {
        CartController controller = new CartController(cartService, orderService, productService, inventoryService);
        Cart cart = new Cart();
        cart.addOrUpdateItem(pen, Quantity.of(2));
        CartCheckoutState state = new CartCheckoutState();
        String token = state.getCurrentToken();
        Order completed = new Order(staffUser.getId(), Cash.CASH);

        CountDownLatch insideCheckout = new CountDownLatch(1);
        CountDownLatch releaseCheckout = new CountDownLatch(1);
        when(orderService.checkout(cart, staffUser, CashPaymentStrategy.CODE)).thenAnswer(inv -> {
            insideCheckout.countDown();
            assertThat(releaseCheckout.await(5, TimeUnit.SECONDS)).isTrue();
            return completed;
        });

        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> controller.checkout(
                    CashPaymentStrategy.CODE, token, cart, state, Optional.of(staffUser),
                    new RedirectAttributesModelMap()));
            assertThat(insideCheckout.await(5, TimeUnit.SECONDS)).isTrue();

            var second = executor.submit(() -> controller.checkout(
                    CashPaymentStrategy.CODE, token, cart, state, Optional.of(staffUser),
                    new RedirectAttributesModelMap()));
            Thread.sleep(100);
            assertThat(second.isDone()).isFalse();
            releaseCheckout.countDown();

            assertThat(first.get(5, TimeUnit.SECONDS)).isEqualTo("redirect:/orders/" + completed.getId());
            assertThat(second.get(5, TimeUnit.SECONDS)).isEqualTo("redirect:/orders/" + completed.getId());
        }

        verify(orderService, times(1)).checkout(cart, staffUser, CashPaymentStrategy.CODE);
        verify(cartService, times(1)).clear(cart);
    }

    @Test
    void checkout_twoDifferentSessionsCanSellInParallelWithoutBlockingEachOther() throws Exception {
        CartController controller = new CartController(cartService, orderService, productService, inventoryService);
        UserAccount staffB = mock(UserAccount.class);
        Cart cartA = new Cart();
        Cart cartB = new Cart();
        cartA.addOrUpdateItem(pen, Quantity.of(1));
        cartB.addOrUpdateItem(pen, Quantity.of(1));
        CartCheckoutState stateA = new CartCheckoutState();
        CartCheckoutState stateB = new CartCheckoutState();
        Order orderA = new Order(staffUser.getId(), Cash.CASH);
        Order orderB = new Order(UserAccountIdentifier.of("staff-2"), Cash.CASH);

        CountDownLatch bothEntered = new CountDownLatch(2);
        when(orderService.checkout(eq(cartA), eq(staffUser), eq(CashPaymentStrategy.CODE))).thenAnswer(inv -> {
            bothEntered.countDown();
            assertThat(bothEntered.await(5, TimeUnit.SECONDS)).isTrue();
            return orderA;
        });
        when(orderService.checkout(eq(cartB), eq(staffB), eq(CashPaymentStrategy.CODE))).thenAnswer(inv -> {
            bothEntered.countDown();
            assertThat(bothEntered.await(5, TimeUnit.SECONDS)).isTrue();
            return orderB;
        });

        try (var executor = Executors.newFixedThreadPool(2)) {
            var futureA = executor.submit(() -> controller.checkout(
                    CashPaymentStrategy.CODE, stateA.getCurrentToken(), cartA, stateA,
                    Optional.of(staffUser), new RedirectAttributesModelMap()));
            var futureB = executor.submit(() -> controller.checkout(
                    CashPaymentStrategy.CODE, stateB.getCurrentToken(), cartB, stateB,
                    Optional.of(staffB), new RedirectAttributesModelMap()));

            assertThat(futureA.get(5, TimeUnit.SECONDS)).isEqualTo("redirect:/orders/" + orderA.getId());
            assertThat(futureB.get(5, TimeUnit.SECONDS)).isEqualTo("redirect:/orders/" + orderB.getId());
        }
    }

    @Test
    void checkout_rejectsStaleTokenWithoutCreatingOrderOrClearingCart() throws Exception {
        Cart cart = new Cart();
        cart.addOrUpdateItem(pen, Quantity.of(2));
        CartCheckoutState state = new CartCheckoutState();
        String staleToken = state.getCurrentToken();
        state.markCartModified();

        mockMvc.perform(post("/cart/checkout")
                        .sessionAttr("cart", cart)
                        .sessionAttr("cartCheckoutState", state)
                        .param("paymentMethodCode", CashPaymentStrategy.CODE)
                        .param("checkoutToken", staleToken))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/cart/view"))
                .andExpect(flash().attributeExists("errorMessage"));

        verify(orderService, never()).checkout(any(), any(), any());
        verify(cartService, never()).clear(any());
    }
    @Test
    void viewCartDetails_flagsProductsDiscontinuedAfterBeingAddedToCart() throws Exception {
        Product discontinuedPen = new Product("Bút cũ ngừng bán", Money.of(4_000, "VND"));
        ProductDetails activeDetails = new ProductDetails(pen.getId(), "Thiên Long", "cây");
        ProductDetails discontinuedDetails = new ProductDetails(discontinuedPen.getId(), "Thiên Long", "cây");
        discontinuedDetails.discontinue();

        Cart cart = new Cart();
        cart.addOrUpdateItem(pen, Quantity.of(1));
        cart.addOrUpdateItem(discontinuedPen, Quantity.of(2));

        when(productService.search("")).thenReturn(List.of(
                new ProductView(pen, activeDetails),
                new ProductView(discontinuedPen, discontinuedDetails)));
        when(cartService.calculateTotal(cart)).thenReturn(Money.of(13_000, "VND"));
        when(orderService.getAvailablePaymentStrategies()).thenReturn(List.of(new CashPaymentStrategy()));

        mockMvc.perform(get("/cart/view").sessionAttr("cart", cart))
                .andExpect(status().isOk())
                .andExpect(view().name("order/cart-detail"))
                .andExpect(model().attribute("hasDiscontinuedItems", true))
                .andExpect(model().attribute("discontinuedProductIds", Set.of(discontinuedPen.getId().toString())));
    }

    @Test
    void checkout_rejectsDirectSubmissionWhenProductIsDiscontinuedWithoutClearingCart() throws Exception {
        Cart cart = new Cart();
        cart.addOrUpdateItem(pen, Quantity.of(1));
        CartCheckoutState state = new CartCheckoutState();

        when(orderService.checkout(cart, staffUser, CashPaymentStrategy.CODE))
                .thenThrow(new ProductDiscontinuedException(pen.getId(), pen.getName()));

        mockMvc.perform(post("/cart/checkout")
                        .sessionAttr("cart", cart)
                        .sessionAttr("cartCheckoutState", state)
                        .param("paymentMethodCode", CashPaymentStrategy.CODE)
                        .param("checkoutToken", state.getCurrentToken()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/cart/view"))
                .andExpect(flash().attributeExists("errorMessage"));

        verify(cartService, never()).clear(any());
    }
    @Test
    void availability_readsStockInBatchAndReturnsStatusForRequestedProducts() throws Exception {
        Product discontinuedPen = new Product("Bút ngừng bán", Money.of(4_000, "VND"));
        ProductDetails activeDetails = new ProductDetails(pen.getId(), "Thiên Long", "cây");
        ProductDetails discontinuedDetails = new ProductDetails(discontinuedPen.getId(), "Thiên Long", "cây");
        discontinuedDetails.discontinue();

        when(inventoryService.findAllItems()).thenReturn(Streamable.of(
                new UniqueInventoryItem(pen, Quantity.of(7)),
                new UniqueInventoryItem(discontinuedPen, Quantity.of(3))));
        when(productService.search("")).thenReturn(List.of(
                new ProductView(pen, activeDetails),
                new ProductView(discontinuedPen, discontinuedDetails)));

        mockMvc.perform(get("/cart/availability")
                        .param("productIds", pen.getId().toString(), discontinuedPen.getId().toString()))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$['" + pen.getId() + "'].stock").value(7))
                .andExpect(jsonPath("$['" + pen.getId() + "'].active").value(true))
                .andExpect(jsonPath("$['" + discontinuedPen.getId() + "'].stock").value(3))
                .andExpect(jsonPath("$['" + discontinuedPen.getId() + "'].active").value(false));

        verify(inventoryService).findAllItems();
        verify(inventoryService, never()).getCurrentQuantity(any());
    }
    @Test
    void salesProducts_returnsActiveProductFragmentWithCurrentStockAndNoStoreHeader() throws Exception {
        Product zeroStockPen = new Product("Bút hết hàng mở lại", Money.of(6_000, "VND"));
        Product discontinuedPen = new Product("Bút ngừng bán", Money.of(4_000, "VND"));
        ProductDetails activeDetails = new ProductDetails(pen.getId(), "Thiên Long", "cây");
        ProductDetails zeroStockDetails = new ProductDetails(zeroStockPen.getId(), "Thiên Long", "cây");
        ProductDetails discontinuedDetails = new ProductDetails(discontinuedPen.getId(), "Thiên Long", "cây");
        discontinuedDetails.discontinue();

        when(productService.search("bút")).thenReturn(List.of(
                new ProductView(pen, activeDetails),
                new ProductView(zeroStockPen, zeroStockDetails),
                new ProductView(discontinuedPen, discontinuedDetails)));
        when(inventoryService.findAllItems()).thenReturn(Streamable.of(
                new UniqueInventoryItem(pen, Quantity.of(7)),
                new UniqueInventoryItem(zeroStockPen, Quantity.of(0)),
                new UniqueInventoryItem(discontinuedPen, Quantity.of(5))));

        mockMvc.perform(get("/cart/products").param("q", "bút"))
                .andExpect(status().isOk())
                .andExpect(view().name("order/cart :: productList"))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(model().attribute("query", "bút"))
                .andExpect(model().attribute("products", List.of(
                        new ProductView(pen, activeDetails),
                        new ProductView(zeroStockPen, zeroStockDetails))))
                .andExpect(model().attributeExists("stockByProductId"));

        verify(inventoryService).findAllItems();
        verify(inventoryService, never()).getCurrentQuantity(any());
    }

    @Test
    void salesProducts_supportsEmptyResultWithoutError() throws Exception {
        when(productService.search("khong-ton-tai")).thenReturn(List.of());
        when(inventoryService.findAllItems()).thenReturn(Streamable.empty());

        mockMvc.perform(get("/cart/products").param("q", "khong-ton-tai"))
                .andExpect(status().isOk())
                .andExpect(view().name("order/cart :: productList"))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(model().attribute("query", "khong-ton-tai"))
                .andExpect(model().attribute("products", List.of()));
    }
    @Test
    void salesProducts_reflectsUpdatedProductNameAndPrice() throws Exception {
        pen.setName("Bút bi TL-027 bản mới");
        pen.setPrice(Money.of(9_000, "VND"));
        ProductDetails details = new ProductDetails(pen.getId(), "Thiên Long", "hộp");

        when(productService.search("")).thenReturn(List.of(new ProductView(pen, details)));
        when(inventoryService.findAllItems())
                .thenReturn(Streamable.of(new UniqueInventoryItem(pen, Quantity.of(10))));

        mockMvc.perform(get("/cart/products"))
                .andExpect(status().isOk())
                .andExpect(view().name("order/cart :: productList"))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(model().attribute("products", List.of(new ProductView(pen, details))));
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