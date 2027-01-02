package com.stationery.store.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.stationery.store.StationeryStoreApplication;
import com.stationery.store.inventory.InsufficientStockException;
import com.stationery.store.inventory.InventoryService;
import com.stationery.store.product.ProductService;
import com.stationery.store.product.ProductForm;
import java.nio.charset.StandardCharsets;
import java.sql.DriverManager;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import org.javamoney.moneta.Money;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.salespointframework.catalog.Catalog;
import org.salespointframework.catalog.Product;
import org.salespointframework.inventory.UniqueInventory;
import org.salespointframework.inventory.UniqueInventoryItem;
import org.salespointframework.order.Cart;
import org.salespointframework.order.Order;
import org.salespointframework.order.OrderManagement;
import org.salespointframework.quantity.Quantity;
import org.salespointframework.useraccount.Password.UnencryptedPassword;
import org.salespointframework.useraccount.Role;
import org.salespointframework.useraccount.UserAccount;
import org.salespointframework.useraccount.UserAccountManagement;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Opt-in PostgreSQL integration tests for the full VND sales & order lifecycle (FR-07 – FR-12).
 * Uses an isolated {@code order_it_<uuid>} schema so the shared {@code app} schema is never mutated.
 * Set {@code ORDER_TEST_DB_URL}, {@code ORDER_TEST_DB_USERNAME}, and {@code ORDER_TEST_DB_PASSWORD},
 * then run {@code ./mvnw -Dtest=OrderPostgresIntegrationTest test}.
 */
@SpringBootTest(classes = StationeryStoreApplication.class)
@AutoConfigureMockMvc
@ActiveProfiles("order-it")
@EnabledIfEnvironmentVariable(named = "ORDER_TEST_DB_URL", matches = ".+")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class OrderPostgresIntegrationTest {

    private static final String SCHEMA = "order_it_" + UUID.randomUUID().toString().replace("-", "");

    @DynamicPropertySource
    static void isolatedDatabase(DynamicPropertyRegistry properties) throws Exception {
        String url = requiredEnvironment("ORDER_TEST_DB_URL");
        String username = requiredEnvironment("ORDER_TEST_DB_USERNAME");
        String password = requiredEnvironment("ORDER_TEST_DB_PASSWORD");
        if (!url.startsWith("jdbc:postgresql:")) {
            throw new IllegalArgumentException("Order integration tests require PostgreSQL");
        }
        try (var connection = DriverManager.getConnection(url, username, password);
             var statement = connection.createStatement()) {
            statement.execute("CREATE SCHEMA \"" + SCHEMA + "\"");
        }
        properties.add("spring.datasource.url", () -> url);
        properties.add("spring.datasource.username", () -> username);
        properties.add("spring.datasource.password", () -> password);
        properties.add("spring.datasource.hikari.schema", () -> SCHEMA);
        properties.add("spring.datasource.hikari.maximum-pool-size", () -> 6);
        properties.add("spring.datasource.hikari.minimum-idle", () -> 0);
        properties.add("spring.datasource.hikari.read-only", () -> false);
        properties.add("spring.datasource.hikari.connection-init-sql", () -> "SET lock_timeout TO '15s'");
        properties.add("spring.jpa.properties.hibernate.default_schema", () -> SCHEMA);
        properties.add("spring.jpa.hibernate.ddl-auto", () -> "create-only");
        properties.add("spring.jpa.open-in-view", () -> false);
    }

    private static String requiredEnvironment(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("Missing explicit test database variable: " + name);
        }
        return value;
    }

    @Autowired OrderService orderService;
    @Autowired InventoryService inventoryService;
    @Autowired ProductService productService;
    @Autowired Catalog<Product> catalog;
    @Autowired UniqueInventory<UniqueInventoryItem> stock;
    @Autowired OrderManagement<Order> orderManagement;
    @Autowired UserAccountManagement users;
    @Autowired PlatformTransactionManager transactions;
    @Autowired MockMvc mvc;

    private TransactionTemplate transaction() {
        TransactionTemplate template = new TransactionTemplate(transactions);
        template.setTimeout(45);
        return template;
    }

    private Product createProduct(long initialStock, long priceVnd) {
        return transaction().execute(status -> {
            Product product = catalog.save(
                    new Product("TEST-NHU-" + UUID.randomUUID(), Money.of(priceVnd, "VND")));
            stock.save(new UniqueInventoryItem(product, Quantity.of(initialStock)));
            return product;
        });
    }

    private UserAccount createUser(String role) {
        return users.create(
                "test-nhu-" + UUID.randomUUID(),
                UnencryptedPassword.of(UUID.randomUUID().toString()),
                Role.of(role));
    }

    private long stockOf(Product product) {
        return transaction().execute(status ->
                inventoryService.getCurrentQuantity(product.getId()).getAmount().longValueExact());
    }

    @Test
    void vndCheckoutWithCashAndBankTransfer_persistsCompletedOrdersAndDeductsStockOnce() {
        Product pen = createProduct(10, 5_000);
        UserAccount staff = createUser("STAFF");

        Cart cashCart = new Cart();
        cashCart.addOrUpdateItem(pen, Quantity.of(3));
        Order cashOrder = orderService.checkout(cashCart, staff, CashPaymentStrategy.CODE);

        assertThat(cashOrder.isCompleted()).isTrue();
        assertThat(cashOrder.getTotal()).isEqualTo(Money.of(15_000, "VND"));
        assertThat(stockOf(pen)).isEqualTo(7);

        Cart transferCart = new Cart();
        transferCart.addOrUpdateItem(pen, Quantity.of(2));
        Order transferOrder = orderService.checkout(transferCart, staff, BankTransferPaymentStrategy.CODE);

        Order reloaded = orderService.getOrderFor(transferOrder.getId(), staff);
        assertThat(reloaded.isCompleted()).isTrue();
        assertThat(reloaded.getPaymentMethod()).isInstanceOf(BankTransferPayment.class);
        assertThat(reloaded.getTotal()).isEqualTo(Money.of(10_000, "VND"));
        assertThat(stockOf(pen)).isEqualTo(5);
    }

    @Test
    void completedOrder_preservesSaleTimeUnitPriceAfterCatalogPriceChanges() {
        Product notebook = createProduct(10, 12_000);
        UserAccount staff = createUser("STAFF");

        Cart cart = new Cart();
        cart.addOrUpdateItem(notebook, Quantity.of(2));
        Order order = orderService.checkout(cart, staff, CashPaymentStrategy.CODE);

        transaction().executeWithoutResult(status -> {
            Product managed = catalog.findById(notebook.getId()).orElseThrow();
            managed.setPrice(Money.of(20_000, "VND"));
            catalog.save(managed);
        });

        Order reloaded = orderService.getOrderFor(order.getId(), staff);
        List<OrderLineView> lines = orderService.toLineViews(reloaded);

        assertThat(reloaded.getTotal()).isEqualTo(Money.of(24_000, "VND"));
        assertThat(lines).singleElement().satisfies(line -> {
            assertThat(line.quantity()).isEqualTo(2L);
            assertThat(line.unitPrice()).isEqualTo(Money.of(12_000, "VND"));
            assertThat(line.lineTotal()).isEqualTo(Money.of(24_000, "VND"));
        });
    }

    @Test
    void insufficientStock_rollsBackOrderAndLeavesStockUnchanged() {
        Product ruler = createProduct(3, 8_000);
        UserAccount staff = createUser("STAFF");

        Cart cart = new Cart();
        cart.addOrUpdateItem(ruler, Quantity.of(5));

        assertThatThrownBy(() -> orderService.checkout(cart, staff, CashPaymentStrategy.CODE))
                .isInstanceOf(InsufficientStockException.class);

        assertThat(stockOf(ruler)).isEqualTo(3);
        assertThat(orderService.findOrdersFor(staff, 0).getContent()).isEmpty();
    }

    @Test
    void checkoutWaitsForDiscontinuationAndRejectsTheSale() throws Exception {
        Product product = createProduct(2, 5_000);
        UserAccount staff = createUser("STAFF");
        Cart cart = new Cart();
        cart.addOrUpdateItem(product, Quantity.of(1));
        var stopped = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var checkoutStarted = new CountDownLatch(1);

        try (var executor = Executors.newFixedThreadPool(2)) {
            var discontinuation = executor.submit(() -> transaction().executeWithoutResult(status -> {
                productService.discontinue(product.getId());
                stopped.countDown();
                try {
                    assertThat(release.await(10, TimeUnit.SECONDS)).isTrue();
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(exception);
                }
            }));
            try {
                assertThat(stopped.await(5, TimeUnit.SECONDS)).isTrue();
                var checkout = executor.submit(() -> {
                    checkoutStarted.countDown();
                    return orderService.checkout(cart, staff, CashPaymentStrategy.CODE);
                });
                assertThat(checkoutStarted.await(5, TimeUnit.SECONDS)).isTrue();
                assertThatThrownBy(() -> checkout.get(500, TimeUnit.MILLISECONDS))
                        .isInstanceOf(TimeoutException.class);
                release.countDown();
                discontinuation.get(5, TimeUnit.SECONDS);
                assertThatThrownBy(() -> checkout.get(5, TimeUnit.SECONDS))
                        .hasCauseInstanceOf(ProductDiscontinuedException.class);
            } finally {
                release.countDown();
            }
        }
        assertThat(stockOf(product)).isEqualTo(2);
        assertThat(orderService.findOrdersFor(staff, 0).getContent()).isEmpty();
    }

    @Test
    void discontinuedProduct_isRejectedWithoutSavingOrderOrReducingStock() {
        Product eraser = createProduct(5, 4_000);
        UserAccount staff = createUser("STAFF");
        productService.discontinue(eraser.getId());

        Cart cart = new Cart();
        cart.addOrUpdateItem(eraser, Quantity.of(1));

        assertThatThrownBy(() -> orderService.checkout(cart, staff, CashPaymentStrategy.CODE))
                .isInstanceOf(ProductDiscontinuedException.class);

        assertThat(stockOf(eraser)).isEqualTo(5);
        assertThat(orderService.findOrdersFor(staff, 0).getContent()).isEmpty();
    }

    @Test
    void twoConcurrentCheckouts_cannotOversellLastRemainingUnit() throws Exception {
        Product lastPen = createProduct(1, 5_000);
        UserAccount staff1 = createUser("STAFF");
        UserAccount staff2 = createUser("STAFF");

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var futures = List.of(staff1, staff2).stream().map(cashier -> executor.submit(() -> {
                Cart cart = new Cart();
                cart.addOrUpdateItem(lastPen, Quantity.of(1));
                ready.countDown();
                if (!start.await(10, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("start timeout");
                }
                try {
                    orderService.checkout(cart, cashier, CashPaymentStrategy.CODE);
                    return true;
                } catch (InsufficientStockException expected) {
                    return false;
                }
            })).toList();
            try {
                assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            } finally {
                start.countDown();
            }
            int succeeded = 0;
            for (var future : futures) {
                if (future.get(45, TimeUnit.SECONDS)) {
                    succeeded++;
                }
            }
            assertThat(succeeded).isEqualTo(1);
        }

        assertThat(stockOf(lastPen)).isZero();
        int totalOrders = orderService.findOrdersFor(staff1, 0).getContent().size() + orderService.findOrdersFor(staff2, 0).getContent().size();
        assertThat(totalOrders).isEqualTo(1);
    }

    @Test
    void editingAProductWaitsForDiscontinuationAndPreservesItsStatus() throws Exception {
        Product product = createProduct(2, 5_000);
        var form = new ProductForm();
        form.setName("Updated pen");
        form.setPrice(java.math.BigDecimal.valueOf(6000));
        form.setBrand("Brand");
        form.setCategory("Pens");
        form.setUnit("Pen");

        var editingStarted = new CountDownLatch(1);
        try (var executor = Executors.newSingleThreadExecutor()) {
            transaction().executeWithoutResult(status -> {
                productService.discontinue(product.getId());
                var edit = executor.submit(() -> {
                    editingStarted.countDown();
                    productService.update(product.getId(), form);
                });
                assertThatThrownBy(() -> {
                    assertThat(editingStarted.await(5, TimeUnit.SECONDS)).isTrue();
                    edit.get(500, TimeUnit.MILLISECONDS);
                }).isInstanceOf(TimeoutException.class);
            });
            executor.shutdown();
            assertThat(executor.awaitTermination(10, TimeUnit.SECONDS)).isTrue();
        }
        var updated = productService.get(product.getId());
        assertThat(updated.product().getName()).isEqualTo("Updated pen");
        assertThat(updated.details().isActive()).isFalse();
    }

    @Test
    void changedPriceRequiresConfirmationBeforeSavingOrderOrDeductingStock() {
        Product product = createProduct(3, 5000);
        UserAccount staff = createUser("STAFF");
        var cart = new Cart();
        cart.addOrUpdateItem(product, Quantity.of(2));
        transaction().executeWithoutResult(status ->
                catalog.findById(product.getId()).orElseThrow().setPrice(Money.of(6000, "VND")));

        assertThatThrownBy(() -> orderService.checkout(cart, staff, CashPaymentStrategy.CODE))
                .isInstanceOf(CartPriceChangedException.class);
        assertThat(cart.iterator().next().getPrice()).isEqualTo(Money.of(12000, "VND"));
        assertThat(orderService.findOrdersFor(staff, 0).getContent()).isEmpty();
        assertThat(stockOf(product)).isEqualTo(3);

        var order = orderService.checkout(cart, staff, CashPaymentStrategy.CODE);
        assertThat(order.getTotal()).isEqualTo(Money.of(12000, "VND"));
        assertThat(stockOf(product)).isEqualTo(1);
    }

    @Test
    void unfinishedOrderDetailsAreUnavailableToOwnerAndManager() {
        UserAccount staff = createUser("STAFF");
        UserAccount manager = createUser("MANAGER");
        var order = orderManagement.save(new Order(staff.getId(), org.salespointframework.payment.Cash.CASH));

        assertThatThrownBy(() -> orderService.getOrderFor(order.getId(), staff))
                .isInstanceOf(OrderNotFoundException.class);
        assertThatThrownBy(() -> orderService.getOrderFor(order.getId(), manager))
                .isInstanceOf(OrderNotFoundException.class);
    }

    @Test
    void orderHistoryPaginatesWithinTheCashiersOwnOrders() {
        Product pen = createProduct(25, 5_000);
        UserAccount owner = createUser("STAFF");
        UserAccount other = createUser("STAFF");
        var cart = new Cart();
        cart.addOrUpdateItem(pen, Quantity.of(1));
        for (int i = 0; i < 21; i++) {
            orderService.checkout(cart, owner, CashPaymentStrategy.CODE);
        }
        orderService.checkout(cart, other, CashPaymentStrategy.CODE);

        var first = orderService.findOrdersFor(owner, 0);
        var last = orderService.findOrdersFor(owner, 1);

        assertThat(first.getContent()).hasSize(20);
        assertThat(first.hasNext()).isTrue();
        assertThat(last.getContent()).hasSize(1);
        assertThat(last.hasNext()).isFalse();
        assertThat(first.getContent()).allMatch(order -> order.getUserAccountIdentifier().equals(owner.getId()));
        assertThat(last.getContent().getFirst().getUserAccountIdentifier()).isEqualTo(owner.getId());
        assertThat(first.getContent()).extracting(Order::getId)
                .doesNotContain(last.getContent().getFirst().getId());
    }

    @Test
    void catalogSearchFiltersBeforePaginatingAndSupportsPartialProductCodes() {
        String name = "TEST-SEARCH-" + UUID.randomUUID();
        var product = transaction().execute(status -> {
            for (int i = 0; i < 20; i++) {
                catalog.save(new Product(name + " " + i, Money.of(5_000, "VND")));
            }
            return catalog.save(new Product(name + " Z", Money.of(5_000, "VND")));
        });

        var first = productService.searchPage(name, 0);
        var last = productService.searchPage(name, 1);
        var byCode = productService.searchPage(product.getId().toString().substring(0, 8), 0);

        assertThat(first.getContent()).hasSize(20);
        assertThat(first.hasNext()).isTrue();
        assertThat(last.getContent()).singleElement().satisfies(view ->
                assertThat(view.product().getId()).isEqualTo(product.getId()));
        assertThat(byCode.getContent()).anyMatch(view -> view.product().getId().equals(product.getId()));
        assertThat(productService.searchPage(name + "%", 0).getContent()).isEmpty();
    }

    @Test
    void productSearchMatchesVietnameseNamesWithOrWithoutAccents() {
        String suffix = UUID.randomUUID().toString();
        var product = transaction().execute(status ->
                catalog.save(new Product("Bút đỏ Ống " + suffix, Money.of(5_000, "VND"))));
        String query = "  BUT DO ONG " + suffix + "  ";

        assertThat(productService.search(query)).singleElement().satisfies(view ->
                assertThat(view.product().getId()).isEqualTo(product.getId()));
        assertThat(productService.searchPage(query, 0).getContent()).singleElement().satisfies(view ->
                assertThat(view.product().getId()).isEqualTo(product.getId()));
        assertThat(productService.searchPage("Bút đỏ Ống " + suffix, 0).getContent()).hasSize(1);
    }

    @Test
    void roleBasedOrderHistory_enforcesOwnershipForStaffAndAllowsManagerToViewAll() {
        Product pen = createProduct(10, 5_000);
        UserAccount staffA = createUser("STAFF");
        UserAccount staffB = createUser("STAFF");
        UserAccount manager = createUser("MANAGER");

        Cart cartA = new Cart();
        cartA.addOrUpdateItem(pen, Quantity.of(1));
        Order orderA = orderService.checkout(cartA, staffA, CashPaymentStrategy.CODE);

        Cart cartB = new Cart();
        cartB.addOrUpdateItem(pen, Quantity.of(2));
        Order orderB = orderService.checkout(cartB, staffB, BankTransferPaymentStrategy.CODE);

        assertThat(orderService.findOrdersFor(staffA, 0).getContent()).extracting(Order::getId).containsExactly(orderA.getId());
        assertThat(orderService.findOrdersFor(manager, 0).getContent())
                .extracting(Order::getId)
                .contains(orderA.getId(), orderB.getId());
        assertThatThrownBy(() -> orderService.getOrderFor(orderB.getId(), staffA))
                .isInstanceOf(OrderAccessDeniedException.class);
    }

    @Test
    void httpFlow_supportsCartViewCheckoutOrderHistoryAndRejectsUnauthorizedAccess() throws Exception {
        Product pen = createProduct(6, 5_000);
        MockHttpSession staffA = login("STAFF");
        MockHttpSession staffB = login("STAFF");

        MvcResult cartPage = mvc.perform(get("/cart").session(staffA))
                .andExpect(status().isOk())
                .andReturn();
        mvc.perform(post("/cart/items").session(staffA)
                        .param("productId", pen.getId().toString())
                        .param("quantity", "2")
                        .param("_csrf", csrf(cartPage)))
                .andExpect(status().is3xxRedirection());

        MvcResult cartDetailPage = mvc.perform(get("/cart/view").session(staffA))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(pen.getName())))
                .andReturn();
        String token = checkoutToken(cartDetailPage);
        MvcResult checkoutResult = mvc.perform(post("/cart/checkout").session(staffA)
                        .param("paymentMethodCode", CashPaymentStrategy.CODE)
                        .param("checkoutToken", token)
                        .param("_csrf", csrf(cartDetailPage)))
                .andExpect(status().is3xxRedirection())
                .andReturn();

        String orderUrl = checkoutResult.getResponse().getRedirectedUrl();
        assertThat(orderUrl).startsWith("/orders/");

        mvc.perform(get(orderUrl).session(staffA))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(pen.getName())))
                .andExpect(content().string(containsString("Hoàn tất")));
        mvc.perform(get("/orders").session(staffA))
                .andExpect(status().isOk());

        // Another staff member must be forbidden from viewing Staff A's order
        mvc.perform(get(orderUrl).session(staffB))
                .andExpect(status().isForbidden());

        // Anonymous user must be redirected to login
        mvc.perform(get("/cart")).andExpect(status().is3xxRedirection());
        mvc.perform(get("/cart/view")).andExpect(status().is3xxRedirection());
        mvc.perform(get("/orders")).andExpect(status().is3xxRedirection());

        assertThat(stockOf(pen)).isEqualTo(4);
    }

    private String csrf(MvcResult result) throws Exception {
        var matcher = Pattern.compile("name=\"_csrf\"[^>]*value=\"([^\"]+)\"")
                .matcher(result.getResponse().getContentAsString());
        assertThat(matcher.find()).isTrue();
        return matcher.group(1);
    }
    private String checkoutToken(MvcResult result) throws Exception {
        var matcher = Pattern.compile("name=\"checkoutToken\"[^>]*value=\"([^\"]+)\"")
                .matcher(result.getResponse().getContentAsString());
        assertThat(matcher.find()).isTrue();
        return matcher.group(1);
    }

    @Test
    void onlyStaffCanAccessSalesWhileManagerCanStillViewOrders() throws Exception {
        var manager = login("MANAGER");
        var staff = login("STAFF");
        var managerDashboard = mvc.perform(get("/dashboard").session(manager))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(managerDashboard).contains("sales-page").doesNotContain("href=\"/cart\"");
        var staffDashboard = mvc.perform(get("/dashboard").session(staff))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(staffDashboard).contains("sales-page", "href=\"/cart\"");
        mvc.perform(get("/cart").session(staff)).andExpect(status().isOk());
        mvc.perform(get("/cart").session(manager)).andExpect(status().isForbidden());
        mvc.perform(get("/cart/view").session(manager)).andExpect(status().isForbidden());
        var history = mvc.perform(get("/orders").session(manager)).andExpect(status().isOk()).andReturn();
        assertThat(history.getResponse().getContentAsString()).doesNotContain("href=\"/cart\"");
        Product product = createProduct(2, 5_000);
        var cart = new Cart();
        cart.addOrUpdateItem(product, Quantity.of(1));
        var completed = orderService.checkout(cart, createUser("STAFF"), CashPaymentStrategy.CODE);
        var detail = mvc.perform(get("/orders/" + completed.getId()).session(manager))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(detail).contains("sales-page").doesNotContain("href=\"/cart\"");
        for (String path : List.of("/cart/items", "/cart/items/sample/update",
                "/cart/items/sample/remove", "/cart/checkout")) {
            mvc.perform(post(path).session(manager).param("_csrf", csrf(history)))
                    .andExpect(status().isForbidden());
        }
    }

    @Test
    void managerCanReactivateWithoutChangingStockOrOrderHistory() throws Exception {
        Product product = createProduct(3, 5000);
        UserAccount cashier = createUser("STAFF");
        var cart = new Cart();
        cart.addOrUpdateItem(product, Quantity.of(1));
        var order = orderService.checkout(cart, cashier, CashPaymentStrategy.CODE);
        productService.discontinue(product.getId());
        assertThat(productService.isAvailableForSale(product.getId())).isFalse();

        String path = "/products/" + product.getId() + "/reactivate";
        var staff = login("STAFF");
        var discontinuedRow = Pattern.compile("(?s)<tr[^>]*data-product-id=\""
                + Pattern.quote(product.getId().toString())
                + "\"[^>]*>(?:(?!</tr>).)*Ngừng bán(?:(?!</tr>).)*</tr>");
        for (String inventoryPath : List.of("/inventory", "/inventory/status")) {
            String inventoryPage = mvc.perform(get(inventoryPath).session(staff))
                    .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
            assertThat(discontinuedRow.matcher(inventoryPage).find()).as(inventoryPath).isTrue();
        }
        var staffPage = mvc.perform(get("/products").session(staff)).andExpect(status().isOk()).andReturn();
        mvc.perform(post(path).session(staff).param("_csrf", csrf(staffPage)))
                .andExpect(status().isForbidden());
        assertThat(productService.isAvailableForSale(product.getId())).isFalse();

        var manager = login("MANAGER");
        var managerPage = mvc.perform(get("/products").session(manager)).andExpect(status().isOk()).andReturn();
        mvc.perform(post(path).session(manager).param("_csrf", csrf(managerPage)))
                .andExpect(status().is3xxRedirection());
        assertThat(productService.isAvailableForSale(product.getId())).isTrue();
        String refreshedInventory = mvc.perform(get("/inventory/status").session(staff))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(discontinuedRow.matcher(refreshedInventory).find()).isFalse();
        assertThat(productService.get(product.getId()).product().getId()).isEqualTo(product.getId());
        assertThat(stockOf(product)).isEqualTo(2);
        assertThat(orderService.getOrderFor(order.getId(), cashier).getTotal()).isEqualTo(Money.of(5000, "VND"));
    }

    @Test
    void repeatedProductCreationWritesOnceButSeparateFormsAllowIdenticalProducts() throws Exception {
        var manager = login("MANAGER");
        String name = "TEST-BUG02-" + UUID.randomUUID();
        var firstForm = mvc.perform(get("/products/new").session(manager)).andExpect(status().isOk()).andReturn();
        var secondForm = mvc.perform(get("/products/new").session(manager)).andExpect(status().isOk()).andReturn();

        try (var executor = Executors.newFixedThreadPool(2)) {
            var start = new CountDownLatch(1);
            var first = executor.submit(() -> {
                start.await();
                submitNewProduct(manager, firstForm, name);
                return null;
            });
            var retry = executor.submit(() -> {
                start.await();
                submitNewProduct(manager, firstForm, name);
                return null;
            });
            start.countDown();
            first.get(20, TimeUnit.SECONDS);
            retry.get(20, TimeUnit.SECONDS);
        }

        var products = productService.searchPage(name, 0).getContent();
        assertThat(products).hasSize(1);
        var firstProductId = products.getFirst().product().getId();
        assertThat(inventoryService.findByProductId(firstProductId)).isPresent();

        submitNewProduct(manager, firstForm, name);
        assertThat(productService.searchPage(name, 0).getContent()).hasSize(1);

        submitNewProduct(manager, secondForm, name);
        var afterSecondForm = productService.searchPage(name, 0).getContent();
        assertThat(afterSecondForm).hasSize(2)
                .allSatisfy(view -> assertThat(inventoryService.findByProductId(view.product().getId())).isPresent())
                .extracting(view -> view.product().getId()).doesNotHaveDuplicates();
    }

    private void submitNewProduct(MockHttpSession manager, MvcResult page, String name) throws Exception {
        var token = Pattern.compile("name=\"creationToken\"[^>]*value=\"([^\"]+)\"")
                .matcher(page.getResponse().getContentAsString());
        assertThat(token.find()).isTrue();
        mvc.perform(post("/products").session(manager)
                        .param("creationToken", token.group(1))
                        .param("_csrf", csrf(page))
                        .param("name", name).param("price", "5000")
                        .param("category", "Bút").param("brand", "Thiên Long").param("unit", "cây"))
                .andExpect(status().is3xxRedirection());
    }

    private MockHttpSession login(String role) throws Exception {
        String username = "test-nhu-http-" + UUID.randomUUID();
        String password = UUID.randomUUID().toString();
        users.create(username, UnencryptedPassword.of(password), Role.of(role));
        MvcResult loginPage = mvc.perform(get("/login")).andExpect(status().isOk()).andReturn();
        MockHttpSession session = (MockHttpSession) loginPage.getRequest().getSession();
        mvc.perform(post("/login").session(session)
                        .param("username", username)
                        .param("password", password)
                        .param("_csrf", csrf(loginPage)))
                .andExpect(status().is3xxRedirection());
        return session;
    }

    @AfterAll
    static void retainedTestSchema() {
        System.out.println("Order test schema retained (test data only): " + SCHEMA);
    }
}
