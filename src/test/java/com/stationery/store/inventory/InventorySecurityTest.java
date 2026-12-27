package com.stationery.store.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.salespointframework.catalog.Catalog;
import org.salespointframework.catalog.Product;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.util.Streamable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.ui.ConcurrentModel;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

/**
 * Verifies real Spring Security {@code @PreAuthorize} enforcement on {@link InventoryController}
 * (FR-02, NFR-03): managers may import stock, while staff may view inventory/history only.
 */
@SpringJUnitConfig(InventorySecurityTest.SecurityTestConfig.class)
class InventorySecurityTest {

    @Autowired
    private InventoryController inventoryController;

    @Autowired
    private InventoryService inventoryService;

    @Autowired
    private Catalog<Product> catalog;

    @Autowired
    private StockAlertController stockAlertController;

    @Test
    void stockSnapshotIsRestrictedToManagerAndStaff() {
        when(inventoryService.findAllItems()).thenReturn(Streamable.empty());
        for (String role : List.of("ROLE_MANAGER", "ROLE_STAFF")) {
            authenticateAs("user", role);
            assertThat(inventoryController.stockStatus(new ConcurrentModel(), new org.springframework.mock.web.MockHttpServletResponse()))
                    .isEqualTo("inventory/stock-status :: snapshot");
        }
        authenticateAs("other", "ROLE_OTHER");
        assertThatThrownBy(() -> inventoryController.stockStatus(new ConcurrentModel(), new org.springframework.mock.web.MockHttpServletResponse()))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void managerAndStaffCanReadStockAlerts() {
        for (String role : List.of("ROLE_MANAGER", "ROLE_STAFF")) {
            authenticateAs("user", role);
            assertThat(stockAlertController.list(new ConcurrentModel())).isEqualTo("inventory/alerts");
        }
    }

    @Test
    void otherRolesCannotReadStockAlerts() {
        authenticateAs("other", "ROLE_OTHER");
        assertThatThrownBy(() -> stockAlertController.list(new ConcurrentModel()))
                .isInstanceOf(AccessDeniedException.class);
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void staffIsDeniedFromImportingStock() {
        authenticateAs("staff1", "ROLE_STAFF");
        StockImportForm form = new StockImportForm();
        form.setProductId("prod-1");
        form.setQuantity(10L);

        assertThatThrownBy(() -> inventoryController.importStock(
                        form,
                        new BeanPropertyBindingResult(form, "importForm"),
                        new StockImportState(),
                        Optional.empty(),
                        new RedirectAttributesModelMap()))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void managerIsAllowedToImportStock() {
        authenticateAs("manager1", "ROLE_MANAGER");
        StockImportForm form = new StockImportForm();
        form.setProductId("prod-1");
        form.setQuantity(10L);
        when(catalog.findById(Product.ProductIdentifier.of("prod-1"))).thenReturn(Optional.empty());

        String view = inventoryController.importStock(
                form,
                new BeanPropertyBindingResult(form, "importForm"),
                new StockImportState(),
                Optional.empty(),
                new RedirectAttributesModelMap());

        assertThat(view).isEqualTo("redirect:/inventory");
    }

    @Test
    void staffIsAllowedToViewInventoryAndHistory() {
        authenticateAs("staff1", "ROLE_STAFF");
        when(inventoryService.findAllItems()).thenReturn(Streamable.empty());
        when(inventoryService.findOutOfStockItems()).thenReturn(Streamable.empty());
        when(inventoryService.findImportHistory()).thenReturn(List.of());
        when(catalog.findAll()).thenReturn(Streamable.empty());

        assertThat(inventoryController.viewInventory(new ConcurrentModel(), Optional.empty(), new StockImportState()))
                .isEqualTo("inventory/index");
        assertThat(inventoryController.viewImportHistory(null, new ConcurrentModel()))
                .isEqualTo("inventory/history");
    }

    @Test
    void unauthenticatedUserIsDeniedFromInventoryViews() {
        SecurityContextHolder.clearContext();

        assertThatThrownBy(() -> inventoryController.viewInventory(new ConcurrentModel(), Optional.empty(), new StockImportState()))
                .isInstanceOf(Exception.class);
    }

    private void authenticateAs(String username, String... authorities) {
        var granted = java.util.Arrays.stream(authorities)
                .map(SimpleGrantedAuthority::new)
                .toList();
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(username, "N/A", granted));
    }

    @Configuration
    @EnableMethodSecurity
    static class SecurityTestConfig {

        @Bean
        StockAlertController stockAlertController() {
            return new StockAlertController(mock(StockAlertService.class));
        }

        @Bean
        InventoryService inventoryService() {
            return mock(InventoryService.class);
        }

        @Bean
        @SuppressWarnings("unchecked")
        Catalog<Product> catalog() {
            return mock(Catalog.class);
        }

        @Bean
        InventoryController inventoryController(InventoryService inventoryService, Catalog<Product> catalog) {
            return new InventoryController(inventoryService, catalog, mock(StockAlertService.class));
        }
    }
}
