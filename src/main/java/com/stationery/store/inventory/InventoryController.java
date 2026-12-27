package com.stationery.store.inventory;

import jakarta.validation.Valid;
import jakarta.servlet.http.HttpServletResponse;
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
import org.springframework.web.bind.annotation.SessionAttributes;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * Thin MVC controller for viewing stock levels (FR-05), recording stock imports,
 * and browsing stock import history (FR-06).
 */
@Controller
@RequestMapping("/inventory")
@SessionAttributes("stockImportState")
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

    @ModelAttribute("stockImportState")
    StockImportState initializeImportState() {
        return new StockImportState();
    }

    /**
     * Displays current inventory levels, out-of-stock summary, and the stock import form (FR-05, FR-06).
     */
    @GetMapping
    @PreAuthorize("hasAnyRole('MANAGER', 'STAFF')")
    public String viewInventory(Model model, @LoggedIn Optional<UserAccount> currentUser,
            @ModelAttribute("stockImportState") StockImportState importState) {
        populateStock(model);
        List<StockImportRecord> recentImports = inventoryService.findRecentImports();
        boolean canImportStock = currentUser
                .map(user -> user.hasRole(MANAGER_ROLE))
                .orElse(false);

        model.addAttribute("recentImports", recentImports);
        model.addAttribute("canImportStock", canImportStock);

        if (canImportStock) {
            model.addAttribute("products", catalog.findAll().toList());
            if (!model.containsAttribute("importForm")) {
                model.addAttribute("importForm", new StockImportForm());
            }
            StockImportForm form = (StockImportForm) model.getAttribute("importForm");
            if (!importState.recognizes(form.getRequestToken())) {
                form.setRequestToken(importState.issueToken());
            }
        }
        return "inventory/index";
    }

    /** Read-only snapshot for refreshing displayed stock without resetting the import form. */
    @GetMapping("/status")
    @PreAuthorize("hasAnyRole('MANAGER', 'STAFF')")
    public String stockStatus(Model model, HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
        populateStock(model);
        return "inventory/stock-status :: snapshot";
    }

    private void populateStock(Model model) {
        List<UniqueInventoryItem> items = inventoryService.findAllItems().toList();
        model.addAttribute("inventoryItems", items);
        model.addAttribute("outOfStockCount", items.stream().filter(item -> !item.getQuantity().isPositive()).count());
        model.addAttribute("stockAlerts", stockAlerts.forItems(items));
    }

    /**
     * Records a stock import for a catalog product (FR-06). Restricted to store managers on the server.
     */
    @PostMapping("/import")
    @PreAuthorize("hasRole('MANAGER')")
    public String importStock(
            @Valid @ModelAttribute("importForm") StockImportForm form,
            BindingResult bindingResult,
            @ModelAttribute("stockImportState") StockImportState importState,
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
            var result = importState.submit(form.getRequestToken(), productId.toString(),
                    form.getQuantity(), actor, form.getNote(),
                    () -> inventoryService.importStock(product.get(), form.getQuantity(), actor, form.getNote()));
            var receipt = result.receipt();
            redirectAttributes.addFlashAttribute("successMessage", result.duplicate()
                    ? "Phiếu nhập này đã được ghi nhận trước đó. Tồn kho không bị cộng lại."
                    : String.format("Đã nhập +%d cho \"%s\" (tồn kho: %d → %d).",
                            receipt.quantityAdded(), receipt.productName(), receipt.stockBefore(), receipt.stockAfter()));
        } catch (StockImportState.InvalidSubmissionException ex) {
            form.setRequestToken(null);
            redirectAttributes.addFlashAttribute("importForm", form);
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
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
