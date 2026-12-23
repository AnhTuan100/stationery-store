package com.stationery.store.inventory;

import jakarta.validation.Valid;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.salespointframework.catalog.Catalog;
import org.salespointframework.catalog.Product;
import org.salespointframework.catalog.Product.ProductIdentifier;
import org.salespointframework.inventory.UniqueInventoryItem;
import org.salespointframework.useraccount.Role;
import org.salespointframework.useraccount.UserAccount;
import org.salespointframework.useraccount.web.LoggedIn;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * Thin MVC controller for viewing stock levels (FR-05), recording stock imports,
 * and browsing stock import history (FR-06).
 */
@Controller
@RequestMapping("/inventory")
public class InventoryController {

    private static final Role MANAGER_ROLE = Role.of("MANAGER");

    private final InventoryService inventoryService;
    private final Catalog<Product> catalog;
    private final StockAlertService stockAlerts;

    public InventoryController(InventoryService inventoryService, Catalog<Product> catalog, StockAlertService stockAlerts) {
        this.inventoryService = Objects.requireNonNull(inventoryService, "inventoryService must not be null");
        this.catalog = Objects.requireNonNull(catalog, "catalog must not be null");
        this.stockAlerts = stockAlerts;
    }

    /**
     * Displays current inventory levels, out-of-stock summary, and the stock import form (FR-05, FR-06).
     */
    @GetMapping
    @PreAuthorize("hasAnyRole('MANAGER', 'STAFF')")
    public String viewInventory(Model model, @LoggedIn Optional<UserAccount> currentUser) {
        List<UniqueInventoryItem> items = inventoryService.findAllItems().toList();
        List<UniqueInventoryItem> outOfStockItems = inventoryService.findOutOfStockItems().toList();
        List<StockImportRecord> recentImports = inventoryService.findImportHistory().stream()
                .limit(10)
                .toList();
        boolean canImportStock = currentUser
                .map(user -> user.hasRole(MANAGER_ROLE))
                .orElse(false);

        model.addAttribute("inventoryItems", items);
        model.addAttribute("outOfStockCount", outOfStockItems.size());
        model.addAttribute("recentImports", recentImports);
        model.addAttribute("canImportStock", canImportStock);
        model.addAttribute("stockAlerts", stockAlerts.current());

        if (canImportStock) {
            model.addAttribute("products", catalog.findAll().toList());
            if (!model.containsAttribute("importForm")) {
                model.addAttribute("importForm", new StockImportForm());
            }
        }
        return "inventory/index";
    }

    /**
     * Records a stock import for a catalog product (FR-06). Restricted to store managers on the server.
     */
    @PostMapping("/import")
    @PreAuthorize("hasRole('MANAGER')")
    public String importStock(
            @Valid @ModelAttribute("importForm") StockImportForm form,
            BindingResult bindingResult,
            @LoggedIn Optional<UserAccount> currentUser,
            RedirectAttributes redirectAttributes) {
        if (bindingResult.hasErrors()) {
            redirectAttributes.addFlashAttribute(
                    "org.springframework.validation.BindingResult.importForm", bindingResult);
            redirectAttributes.addFlashAttribute("importForm", form);
            redirectAttributes.addFlashAttribute(
                    "errorMessage", "Dữ liệu nhập kho không hợp lệ. Vui lòng kiểm tra lại.");
            return "redirect:/inventory";
        }

        ProductIdentifier productId = ProductIdentifier.of(form.getProductId().trim());
        Optional<Product> product = catalog.findById(productId);
        if (product.isEmpty()) {
            redirectAttributes.addFlashAttribute("importForm", form);
            redirectAttributes.addFlashAttribute("errorMessage", "Không tìm thấy sản phẩm trong danh mục.");
            return "redirect:/inventory";
        }

        String actor = currentUser.map(UserAccount::getUsername).orElse("manager");
        try {
            StockImportRecord record = inventoryService.importStock(
                    product.get(), form.getQuantity(), actor, form.getNote());
            redirectAttributes.addFlashAttribute(
                    "successMessage",
                    String.format(
                            "Đã nhập +%d cho \"%s\" (tồn kho: %d → %d).",
                            record.getQuantityAdded(),
                            record.getProductName(),
                            record.getStockBefore(),
                            record.getStockAfter()));
        } catch (InvalidQuantityException ex) {
            redirectAttributes.addFlashAttribute("importForm", form);
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        } catch (ConcurrencyFailureException ex) {
            redirectAttributes.addFlashAttribute("importForm", form);
            redirectAttributes.addFlashAttribute(
                    "errorMessage", "Kho đang được cập nhật. Vui lòng kiểm tra tồn kho và thử lại.");
        }

        return "redirect:/inventory";
    }

    /**
     * Displays the full stock import audit history, optionally filtered by product identifier (FR-06).
     */
    @GetMapping("/history")
    @PreAuthorize("hasAnyRole('MANAGER', 'STAFF')")
    public String viewImportHistory(
            @RequestParam(name = "productId", required = false) String productId,
            Model model) {
        List<StockImportRecord> records;
        if (productId != null && !productId.isBlank()) {
            ProductIdentifier identifier = ProductIdentifier.of(productId.trim());
            records = inventoryService.findImportHistoryByProduct(identifier);
            model.addAttribute("selectedProductId", productId.trim());
        } else {
            records = inventoryService.findImportHistory();
            model.addAttribute("selectedProductId", "");
        }

        model.addAttribute("importRecords", records);
        model.addAttribute("products", catalog.findAll().toList());
        return "inventory/history";
    }
}
