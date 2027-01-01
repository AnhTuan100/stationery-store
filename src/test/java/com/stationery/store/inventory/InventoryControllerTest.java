package com.stationery.store.inventory;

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

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.javamoney.moneta.Money;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.dao.CannotAcquireLockException;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.salespointframework.catalog.Catalog;
import org.salespointframework.catalog.Product;
import org.salespointframework.inventory.UniqueInventoryItem;
import org.salespointframework.quantity.Quantity;
import org.salespointframework.useraccount.Role;
import org.salespointframework.useraccount.UserAccount;
import org.salespointframework.useraccount.web.LoggedIn;
import org.springframework.core.MethodParameter;
import org.springframework.data.util.Streamable;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

@ExtendWith(MockitoExtension.class)
class InventoryControllerTest {

    @Mock
    private InventoryService inventoryService;

    @Mock
    private Catalog<Product> catalog;

    private MockMvc mockMvc;
    private UserAccount managerAccount;
    private Product notebook;
    private StockImportState importState;
    private String requestToken;

    @BeforeEach
    void setUp() {
        managerAccount = mock(UserAccount.class);
        org.mockito.Mockito.lenient().when(managerAccount.getUsername()).thenReturn("trang_manager");
        org.mockito.Mockito.lenient().when(managerAccount.hasRole(Role.of("MANAGER"))).thenReturn(true);

        importState = new StockImportState();
        requestToken = importState.issueToken();
        mockMvc = buildMockMvc(Optional.of(managerAccount));
        notebook = new Product("Vo 200 trang Thien Long", Money.of(15_000, "VND"));
    }

    private MockMvc buildMockMvc(Optional<UserAccount> loggedInUser) {
        LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean();
        validator.afterPropertiesSet();

        InventoryController controller = new InventoryController(inventoryService, catalog, mock(StockAlertService.class));
        return MockMvcBuilders.standaloneSetup(controller)
                .setValidator(validator)
                .setCustomArgumentResolvers(new LoggedInUserResolver(loggedInUser))
                .build();
    }

    @Test
    void stockStatusReadsCurrentStockWithoutLoadingImportFormOrHistory() throws Exception {
        when(inventoryService.findAllItems()).thenReturn(Streamable.of(new UniqueInventoryItem(notebook, Quantity.of(4))));
        mockMvc.perform(get("/inventory/status"))
                .andExpect(status().isOk())
                .andExpect(view().name("inventory/stock-status :: snapshot"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header().string("Cache-Control", "no-store"))
                .andExpect(model().attribute("outOfStockCount", 0L));
        verify(inventoryService, never()).findRecentImports();
        verify(catalog, never()).findAll();
        verify(inventoryService, never()).importStock(any(), anyLong(), any(), any());
    }

    @Test
    void viewInventory_showsImportFormForManager() throws Exception {
        UniqueInventoryItem item = new UniqueInventoryItem(notebook, Quantity.of(12));
        when(inventoryService.findAllItems()).thenReturn(Streamable.of(item));
        when(inventoryService.findRecentImports()).thenReturn(List.of());
        when(catalog.findAll()).thenReturn(Streamable.of(notebook));

        mockMvc.perform(get("/inventory"))
                .andExpect(status().isOk())
                .andExpect(view().name("inventory/index"))
                .andExpect(model().attribute("outOfStockCount", 0L))
                .andExpect(model().attribute("canImportStock", true))
                .andExpect(model().attributeExists("inventoryItems", "products", "recentImports", "importForm"));
    }

    @Test
    void viewInventory_hidesImportFormForStaff() throws Exception {
        UserAccount staffAccount = mock(UserAccount.class);
        when(staffAccount.hasRole(Role.of("MANAGER"))).thenReturn(false);

        UniqueInventoryItem item = new UniqueInventoryItem(notebook, Quantity.of(12));
        when(inventoryService.findAllItems()).thenReturn(Streamable.of(item));
        when(inventoryService.findRecentImports()).thenReturn(List.of());

        MockMvc staffMockMvc = buildMockMvc(Optional.of(staffAccount));
        staffMockMvc.perform(get("/inventory"))
                .andExpect(status().isOk())
                .andExpect(view().name("inventory/index"))
                .andExpect(model().attribute("canImportStock", false))
                .andExpect(model().attributeDoesNotExist("importForm", "products"));
    }

    @Test
    void importStock_recordsImportAndRedirectsWithSuccessMessage_whenInputIsValid() throws Exception {
        StockImportRecord saved = new StockImportRecord(
                notebook.getId(),
                notebook.getName(),
                25L,
                10L,
                35L,
                "trang_manager",
                "Nhap bo sung",
                LocalDateTime.of(2026, 12, 20, 11, 0));

        when(catalog.findById(notebook.getId())).thenReturn(Optional.of(notebook));
        when(inventoryService.importStock(notebook, 25L, "trang_manager", "Nhap bo sung")).thenReturn(saved);

        mockMvc.perform(post("/inventory/import").sessionAttr("stockImportState", importState).param("requestToken", requestToken)
                        .param("productId", notebook.getId().toString())
                        .param("quantity", "25")
                        .param("note", "Nhap bo sung"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/inventory"))
                .andExpect(flash().attributeExists("successMessage"));

        verify(inventoryService).importStock(notebook, 25L, "trang_manager", "Nhap bo sung");
    }

    @Test
    void importStock_rejectsNonPositiveQuantityAndRedirectsWithErrorMessage() throws Exception {
        mockMvc.perform(post("/inventory/import").sessionAttr("stockImportState", importState).param("requestToken", requestToken)
                        .param("productId", notebook.getId().toString())
                        .param("quantity", "0"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/inventory"))
                .andExpect(flash().attributeExists("errorMessage"));

        verify(inventoryService, never()).importStock(any(), anyLong(), any(), any());
    }

    @Test
    void importStock_preservesDecimalInputAndResolvesReadableFieldError() throws Exception {
        var response = mockMvc.perform(post("/inventory/import").sessionAttr("stockImportState", importState).param("requestToken", requestToken)
                        .param("productId", notebook.getId().toString())
                        .param("quantity", "1.5")
                        .param("note", "Nhập bổ sung"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/inventory"))
                .andReturn();

        var errors = (org.springframework.validation.BindingResult) response.getFlashMap()
                .get("org.springframework.validation.BindingResult.importForm");
        var error = errors.getFieldError("quantity");
        org.assertj.core.api.Assertions.assertThat(error).isNotNull();
        org.assertj.core.api.Assertions.assertThat(error.getRejectedValue()).isEqualTo("1.5");
        var messages = new org.springframework.context.support.ResourceBundleMessageSource();
        messages.setBasename("messages");
        messages.setDefaultEncoding("UTF-8");
        org.assertj.core.api.Assertions.assertThat(messages.getMessage(error, java.util.Locale.forLanguageTag("vi")))
                .isEqualTo("Số lượng nhập phải là số nguyên dương, không nhập chữ hoặc số thập phân.");
        verify(inventoryService, never()).importStock(any(), anyLong(), any(), any());
    }

    @Test
    void importStock_redirectsWithErrorMessage_whenProductDoesNotExist() throws Exception {
        when(catalog.findById(notebook.getId())).thenReturn(Optional.empty());

        mockMvc.perform(post("/inventory/import").sessionAttr("stockImportState", importState).param("requestToken", requestToken)
                        .param("productId", notebook.getId().toString())
                        .param("quantity", "10"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/inventory"))
                .andExpect(flash().attributeExists("errorMessage"));

        verify(inventoryService, never()).importStock(any(), anyLong(), any(), any());
    }

    @Test
    void viewImportHistory_filtersByProductIdWhenProvided() throws Exception {
        when(inventoryService.findImportHistoryByProduct(eq(notebook.getId()))).thenReturn(List.of());
        when(catalog.findAll()).thenReturn(Streamable.of(notebook));

        mockMvc.perform(get("/inventory/history").param("productId", notebook.getId().toString()))
                .andExpect(status().isOk())
                .andExpect(view().name("inventory/history"))
                .andExpect(model().attribute("selectedProductId", notebook.getId().toString()))
                .andExpect(model().attributeExists("importRecords", "products"));

        verify(inventoryService).findImportHistoryByProduct(notebook.getId());
    }


    @ParameterizedTest
    @ValueSource(strings = {"-3", "1.5", "", "9223372036854775808"})
    void importStock_rejectsInvalidOrUnrepresentableQuantity(String quantity) throws Exception {
        mockMvc.perform(post("/inventory/import").sessionAttr("stockImportState", importState).param("requestToken", requestToken)
                        .param("productId", notebook.getId().toString())
                        .param("quantity", quantity))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/inventory"))
                .andExpect(flash().attributeExists("errorMessage", "importForm"));
        verify(inventoryService, never()).importStock(any(), anyLong(), any(), any());
    }

    @Test
    void importStock_rejectsMissingProductAndOverlongNote() throws Exception {
        mockMvc.perform(post("/inventory/import").sessionAttr("stockImportState", importState).param("requestToken", requestToken).param("productId", " ").param("quantity", "1"))
                .andExpect(flash().attributeExists("errorMessage"));
        mockMvc.perform(post("/inventory/import").sessionAttr("stockImportState", importState).param("requestToken", requestToken)
                        .param("productId", notebook.getId().toString())
                        .param("quantity", "1").param("note", "x".repeat(501)))
                .andExpect(flash().attributeExists("errorMessage"));
        verify(inventoryService, never()).importStock(any(), anyLong(), any(), any());
    }

    @Test
    void importStock_preservesFormAndExplainsLockContention() throws Exception {
        when(catalog.findById(notebook.getId())).thenReturn(Optional.of(notebook));
        when(inventoryService.importStock(notebook, 1L, "trang_manager", "test"))
                .thenThrow(new CannotAcquireLockException("test lock timeout"));
        mockMvc.perform(post("/inventory/import").sessionAttr("stockImportState", importState).param("requestToken", requestToken)
                        .param("productId", notebook.getId().toString())
                        .param("quantity", "1").param("note", "test"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/inventory"))
                .andExpect(flash().attributeExists("errorMessage", "importForm"))
                .andExpect(flash().attributeExists("errorMessage"));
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
