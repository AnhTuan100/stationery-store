package com.stationery.store.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.stationery.store.StationeryStoreApplication;
import java.sql.DriverManager;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Pattern;
import org.javamoney.moneta.Money;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.salespointframework.catalog.Catalog;
import org.salespointframework.catalog.Product;
import org.salespointframework.inventory.UniqueInventory;
import org.salespointframework.inventory.UniqueInventoryItem;
import org.salespointframework.order.Order;
import org.salespointframework.order.Order.OrderIdentifier;
import org.salespointframework.order.OrderManagement;
import org.salespointframework.payment.Cash;
import org.salespointframework.quantity.Quantity;
import org.salespointframework.useraccount.Password.UnencryptedPassword;
import org.salespointframework.useraccount.Role;
import org.salespointframework.useraccount.UserAccount.UserAccountIdentifier;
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
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Opt-in PostgreSQL regressions. Never falls back to DB_* or the shared app schema.
 * Each run creates a fresh inventory_it_<uuid> schema and retains it for inspection.
 * Explicitly set INVENTORY_TEST_DB_URL, INVENTORY_TEST_DB_USERNAME and
 * INVENTORY_TEST_DB_PASSWORD; run ./mvnw -Dtest=InventoryPostgresIntegrationTest test.
 */
@SpringBootTest(classes = StationeryStoreApplication.class)
@AutoConfigureMockMvc
@ActiveProfiles("inventory-it")
@EnabledIfEnvironmentVariable(named = "INVENTORY_TEST_DB_URL", matches = ".+")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class InventoryPostgresIntegrationTest {
    private static final String SCHEMA = "inventory_it_" + UUID.randomUUID().toString().replace("-", "");

    @DynamicPropertySource
    static void isolatedDatabase(DynamicPropertyRegistry properties) throws Exception {
        String url = requiredEnvironment("INVENTORY_TEST_DB_URL");
        String username = requiredEnvironment("INVENTORY_TEST_DB_USERNAME");
        String password = requiredEnvironment("INVENTORY_TEST_DB_PASSWORD");
        if (!url.startsWith("jdbc:postgresql:")) {
            throw new IllegalArgumentException("Inventory integration tests require PostgreSQL");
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

    @Autowired InventoryService inventory;
    @Autowired UniqueInventory<UniqueInventoryItem> stock;
    @Autowired Catalog<Product> catalog;
    @Autowired OrderManagement<Order> orders;
    @Autowired UserAccountManagement users;
    @Autowired PlatformTransactionManager transactions;
    @Autowired MockMvc mvc;

    private TransactionTemplate transaction() {
        TransactionTemplate template = new TransactionTemplate(transactions);
        template.setTimeout(45);
        return template;
    }

    private Product product(long initialStock) {
        return product(initialStock, "VND");
    }

    private Product product(long initialStock, String currency) {
        return transaction().execute(status -> {
            Product product = catalog.save(new Product("TEST-TRANG-" + UUID.randomUUID(), Money.of(1000, currency)));
            if (initialStock >= 0) {
                stock.save(new UniqueInventoryItem(product, Quantity.of(initialStock)));
            }
            return product;
        });
    }

    private long quantity(Product product) {
        return transaction().execute(status -> inventory.getCurrentQuantity(product.getId()).getAmount().longValueExact());
    }

    @ParameterizedTest
    @ValueSource(longs = {-1, 0})
    void importPersistsStockAndAuditAcrossTransactions(long initialStock) {
        Product product = product(initialStock);
        inventory.importStock(product, 7, "test-manager", "TEST_ONLY initial");
        inventory.importStock(product, 3, "test-manager", "TEST_ONLY additional");

        assertThat(quantity(product)).isEqualTo(10);
        List<StockImportRecord> history = inventory.findImportHistoryByProduct(product.getId());
        assertThat(history).hasSize(2);
        assertThat(history).extracting(StockImportRecord::getQuantityAdded).containsExactlyInAnyOrder(7L, 3L);
        assertThat(history).allSatisfy(record -> {
            assertThat(record.getStockAfter()).isEqualTo(record.getStockBefore() + record.getQuantityAdded());
            assertThat(record.getImportedBy()).isEqualTo("test-manager");
            assertThat(record.getImportedAt()).isNotNull();
        });
    }

    @Test
    void rollbackDiscardsBothImportedStockAndHistory() {
        Product product = product(5);
        assertThatThrownBy(() -> transaction().executeWithoutResult(status -> {
            inventory.importStock(product, 7, "test-manager", "TEST_ONLY rolled back");
            throw new IllegalStateException("simulated failure");
        })).isInstanceOf(IllegalStateException.class);
        assertThat(quantity(product)).isEqualTo(5);
        assertThat(inventory.findImportHistoryByProduct(product.getId())).isEmpty();
    }

    @Test
    void concurrentImportsDoNotLoseUpdatesOrAuditTransitions() throws Exception {
        Product product = product(0);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var futures = List.of(7L, 3L).stream().map(amount -> executor.submit(() -> {
                ready.countDown();
                if (!start.await(10, TimeUnit.SECONDS)) throw new IllegalStateException("start timeout");
                return inventory.importStock(product, amount, "test-manager", "TEST_ONLY concurrent");
            })).toList();
            try {
                assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            } finally {
                start.countDown();
            }
            for (var future : futures) future.get(45, TimeUnit.SECONDS);
        }
        assertThat(quantity(product)).isEqualTo(10);
        var history = inventory.findImportHistoryByProduct(product.getId()).stream()
                .sorted(java.util.Comparator.comparingLong(StockImportRecord::getStockBefore)).toList();
        assertThat(history).hasSize(2);
        assertThat(history.get(0).getStockBefore()).isZero();
        assertThat(history.get(0).getStockAfter()).isEqualTo(history.get(1).getStockBefore());
        assertThat(history.get(1).getStockAfter()).isEqualTo(10);
    }

    @Test
    void checkoutStockCheckRequiresTheCallersTransaction() {
        Order order = new Order(UserAccountIdentifier.of(UUID.randomUUID().toString()), Cash.CASH);
        assertThatThrownBy(() -> inventory.lockAndVerifyOrderStock(order))
                .isInstanceOf(IllegalTransactionStateException.class);
    }

    @Test
    void stockCheckAcceptsVndOrdersWithoutDependingOnPaymentTotals() {
        Product product = product(5);
        Order order = new Order(testUser("STAFF"), Cash.CASH);
        order.addOrderLine(product, Quantity.of(2));
        transaction().executeWithoutResult(status -> inventory.lockAndVerifyOrderStock(order));
        assertThat(quantity(product)).isEqualTo(5);
    }

    // Framework lifecycle tests use its native EUR totals. Plain VND Order payment
    // currently fails in Salespoint's empty charge-line total (see verification docs).
    private UserAccountIdentifier testUser(String role) {
        return users.create("test-trang-" + UUID.randomUUID(),
                UnencryptedPassword.of(UUID.randomUUID().toString()), Role.of(role)).getId();
    }

    private void complete(Product product, long amount, UserAccountIdentifier user,
            AtomicReference<OrderIdentifier> identifier, boolean failAfterCompletion) {
        transaction().executeWithoutResult(status -> {
            Order order = new Order(user, Cash.CASH);
            order.addOrderLine(product, Quantity.of(amount));
            order = orders.save(order);
            identifier.set(order.getId());
            assertThat(orders.payOrder(order)).isTrue();
            inventory.lockAndVerifyOrderStock(order);
            orders.completeOrder(order);
            assertThat(order.isCompleted()).isTrue();
            if (failAfterCompletion) throw new IllegalStateException("simulated checkout failure");
        });
    }

    @Test
    void salespointCompletionDeductsStockExactlyOnce() {
        Product product = product(5, "EUR");
        AtomicReference<OrderIdentifier> identifier = new AtomicReference<>();
        complete(product, 2, testUser("STAFF"), identifier, false);
        assertThat(quantity(product)).isEqualTo(3);
        assertThat(orders.get(identifier.get())).isPresent().get().matches(Order::isCompleted);
    }

    @Test
    void insufficientStockRollsBackOrderAndLeavesStockUntouched() {
        Product product = product(5, "EUR");
        UserAccountIdentifier user = testUser("STAFF");
        AtomicReference<OrderIdentifier> identifier = new AtomicReference<>();
        assertThatThrownBy(() -> complete(product, 6, user, identifier, false))
                .isInstanceOf(InsufficientStockException.class);
        assertThat(quantity(product)).isEqualTo(5);
        assertThat(orders.get(identifier.get())).isEmpty();
    }

    @Test
    void failureAfterFrameworkCompletionRollsBackOrderAndDeduction() {
        Product product = product(5, "EUR");
        UserAccountIdentifier user = testUser("STAFF");
        AtomicReference<OrderIdentifier> identifier = new AtomicReference<>();
        assertThatThrownBy(() -> complete(product, 2, user, identifier, true))
                .isInstanceOf(IllegalStateException.class).hasMessage("simulated checkout failure");
        assertThat(quantity(product)).isEqualTo(5);
        assertThat(orders.get(identifier.get())).isEmpty();
    }

    @Test
    void twoConcurrentCheckoutsCannotSellTheLastUnitTwice() throws Exception {
        Product product = product(1, "EUR");
        UserAccountIdentifier user = testUser("STAFF");
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var futures = List.of(1, 2).stream().map(attempt -> executor.submit(() -> {
                ready.countDown();
                if (!start.await(10, TimeUnit.SECONDS)) throw new IllegalStateException("start timeout");
                try {
                    complete(product, 1, user, new AtomicReference<>(), false);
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
            int completed = 0;
            for (var future : futures) if (future.get(45, TimeUnit.SECONDS)) completed++;
            assertThat(completed).isEqualTo(1);
        }
        assertThat(quantity(product)).isZero();
        assertThat(orders.findBy(users.get(user).orElseThrow()).stream().filter(Order::isCompleted)).hasSize(1);
    }

    @Test
    void fiveStaffSellingTogetherCannotOversellAndSnapshotShowsCommittedStock() throws Exception {
        Product product = product(10, "EUR");
        var staff = java.util.stream.IntStream.range(0, 5).mapToObj(i -> testUser("STAFF")).toList();
        var ready = new CountDownLatch(5);
        var start = new CountDownLatch(1);
        int completed = 0;
        try (var executor = Executors.newFixedThreadPool(5)) {
            var futures = staff.stream().map(user -> executor.submit(() -> {
                ready.countDown();
                if (!start.await(10, TimeUnit.SECONDS)) throw new IllegalStateException("start timeout");
                try {
                    complete(product, 3, user, new AtomicReference<>(), false);
                    return true;
                } catch (InsufficientStockException expected) {
                    return false;
                }
            })).toList();
            try { assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue(); }
            finally { start.countDown(); }
            for (var future : futures) if (future.get(45, TimeUnit.SECONDS)) completed++;
        }
        assertThat(completed).isEqualTo(3);
        assertThat(quantity(product)).isEqualTo(1);
        var session = login("STAFF");
        var snapshot = mvc.perform(get("/inventory/status").session(session))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(snapshot).contains("data-product-id=\"" + product.getId() + "\" data-quantity=\"1\"");
        mvc.perform(get("/inventory/status")).andExpect(status().is3xxRedirection());
        assertThat(quantity(product)).isEqualTo(1);
    }

    private String csrf(MvcResult result) throws Exception {
        var matcher = Pattern.compile("name=\"_csrf\"[^>]*value=\"([^\"]+)\"")
                .matcher(result.getResponse().getContentAsString());
        assertThat(matcher.find()).isTrue();
        return matcher.group(1);
    }

    private MockHttpSession login(String role) throws Exception {
        String username = "test-trang-http-" + UUID.randomUUID();
        String password = UUID.randomUUID().toString();
        users.create(username, UnencryptedPassword.of(password), Role.of(role));
        MvcResult login = mvc.perform(get("/login")).andExpect(status().isOk()).andReturn();
        MockHttpSession session = (MockHttpSession) login.getRequest().getSession();
        mvc.perform(post("/login").session(session)
                        .param("username", username).param("password", password).param("_csrf", csrf(login)))
                .andExpect(status().is3xxRedirection());
        return session;
    }

    @Test
    void actualApplicationSecurityAllowsManagerImportsAndRejectsStaffAndAnonymous() throws Exception {
        Product product = product(0);
        MockHttpSession manager = login("MANAGER");
        MvcResult form = mvc.perform(get("/inventory").session(manager)).andExpect(status().isOk()).andReturn();
        mvc.perform(post("/inventory/import").session(manager)
                        .param("productId", product.getId().toString()).param("quantity", "2")
                        .param("note", "TEST_ONLY security").param("requestToken", importToken(form)).param("_csrf", csrf(form)))
                .andExpect(status().is3xxRedirection());
        assertThat(quantity(product)).isEqualTo(2);
        MockHttpSession staff = login("STAFF");
        MvcResult staffPage = mvc.perform(get("/inventory").session(staff))
                .andExpect(status().isOk()).andReturn();
        mvc.perform(post("/inventory/import").session(staff)
                        .param("productId", product.getId().toString()).param("quantity", "5")
                        .param("_csrf", csrf(staffPage)))
                .andExpect(status().isForbidden());
        mvc.perform(get("/inventory/history").session(staff)).andExpect(status().isOk());
        mvc.perform(get("/inventory")).andExpect(status().is3xxRedirection());
        assertThat(quantity(product)).isEqualTo(2);
        assertThat(inventory.findImportHistoryByProduct(product.getId())).hasSize(1);
    }

    @Test
    void repeatedImportSubmissionAddsStockAndAuditOnlyOnce() throws Exception {
        Product product = product(0);
        MockHttpSession manager = login("MANAGER");
        MvcResult form = mvc.perform(get("/inventory").session(manager)).andReturn();
        String requestToken = importToken(form);
        for (int attempt = 0; attempt < 2; attempt++) {
            mvc.perform(post("/inventory/import").session(manager)
                            .param("requestToken", requestToken)
                            .param("productId", product.getId().toString()).param("quantity", "2")
                            .param("note", "same request").param("_csrf", csrf(form)))
                    .andExpect(status().is3xxRedirection());
        }
        assertThat(quantity(product)).isEqualTo(2);
        assertThat(inventory.findImportHistoryByProduct(product.getId())).hasSize(1);
    }

    @Test
    void concurrentHttpImportsWithSameTokenCommitOneStockChange() throws Exception {
        Product product = product(0);
        MockHttpSession manager = login("MANAGER");
        MvcResult form = mvc.perform(get("/inventory").session(manager)).andReturn();
        String token = importToken(form), csrfToken = csrf(form);
        var start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var attempts = List.of(1, 2).stream().map(i -> executor.submit(() -> {
                if (!start.await(10, TimeUnit.SECONDS)) throw new IllegalStateException("timeout");
                return mvc.perform(post("/inventory/import").session(manager)
                                .param("requestToken", token).param("productId", product.getId().toString())
                                .param("quantity", "2").param("_csrf", csrfToken))
                        .andExpect(status().is3xxRedirection()).andReturn();
            })).toList();
            start.countDown();
            for (var result : attempts) assertThat(result.get(30, TimeUnit.SECONDS).getFlashMap().containsKey("successMessage")).isTrue();
        }
        assertThat(quantity(product)).isEqualTo(2);
        assertThat(inventory.findImportHistoryByProduct(product.getId())).hasSize(1);
    }

    @Test
    void separateImportFormsAllowSeparateReceiptsAndRejectChangedReplay() throws Exception {
        Product product = product(0);
        MockHttpSession manager = login("MANAGER");
        MvcResult first = mvc.perform(get("/inventory").session(manager)).andReturn();
        MvcResult second = mvc.perform(get("/inventory").session(manager)).andReturn();
        assertThat(importToken(first)).isNotEqualTo(importToken(second));
        for (var form : List.of(first, second)) {
            mvc.perform(post("/inventory/import").session(manager)
                            .param("requestToken", importToken(form))
                            .param("productId", product.getId().toString()).param("quantity", "2")
                            .param("_csrf", csrf(form)))
                    .andExpect(status().is3xxRedirection());
        }
        var changed = mvc.perform(post("/inventory/import").session(manager)
                        .param("requestToken", importToken(first))
                        .param("productId", product.getId().toString()).param("quantity", "3")
                        .param("_csrf", csrf(first)))
                .andExpect(status().is3xxRedirection()).andReturn();
        assertThat(changed.getFlashMap().containsKey("errorMessage")).isTrue();
        assertThat(quantity(product)).isEqualTo(4);
        assertThat(inventory.findImportHistoryByProduct(product.getId())).hasSize(2);
    }

    @Test
    void validationFailureKeepsTheFormRetryableWithoutRecordingStock() throws Exception {
        Product product = product(0);
        MockHttpSession manager = login("MANAGER");
        MvcResult form = mvc.perform(get("/inventory").session(manager)).andReturn();
        String token = importToken(form);
        var invalid = mvc.perform(post("/inventory/import").session(manager)
                        .param("requestToken", token).param("productId", product.getId().toString())
                        .param("quantity", "0").param("_csrf", csrf(form))).andReturn();
        assertThat(quantity(product)).isZero();
        var retry = mvc.perform(get("/inventory").session(manager).flashAttrs(invalid.getFlashMap()))
                .andExpect(status().isOk()).andReturn();
        assertThat(importToken(retry)).isEqualTo(token);
        mvc.perform(post("/inventory/import").session(manager)
                        .param("requestToken", token).param("productId", product.getId().toString())
                        .param("quantity", "2").param("_csrf", csrf(retry)))
                .andExpect(status().is3xxRedirection());
        assertThat(quantity(product)).isEqualTo(2);
        assertThat(inventory.findImportHistoryByProduct(product.getId())).hasSize(1);
    }

    @Test
    void anotherSessionsTokenAndMissingTokenCannotImportStock() throws Exception {
        Product product = product(0);
        MockHttpSession first = login("MANAGER"), second = login("MANAGER");
        MvcResult firstForm = mvc.perform(get("/inventory").session(first)).andReturn();
        MvcResult secondForm = mvc.perform(get("/inventory").session(second)).andReturn();
        for (String token : List.of("", importToken(firstForm))) {
            var rejected = mvc.perform(post("/inventory/import").session(second)
                            .param("requestToken", token).param("productId", product.getId().toString())
                            .param("quantity", "2").param("_csrf", csrf(secondForm)))
                    .andExpect(status().is3xxRedirection()).andReturn();
            assertThat(rejected.getFlashMap().containsKey("errorMessage")).isTrue();
        }
        assertThat(quantity(product)).isZero();
        assertThat(inventory.findImportHistoryByProduct(product.getId())).isEmpty();
    }

    private String importToken(MvcResult result) throws Exception {
        var matcher = Pattern.compile("name=\"requestToken\"[^>]*value=\"([^\"]+)\"")
                .matcher(result.getResponse().getContentAsString());
        assertThat(matcher.find()).as("stock import form has a one-time request token").isTrue();
        return matcher.group(1);
    }

    @AfterAll
    static void retainedTestSchema() {
        System.out.println("Inventory test schema retained (test data only): " + SCHEMA);
    }
}
