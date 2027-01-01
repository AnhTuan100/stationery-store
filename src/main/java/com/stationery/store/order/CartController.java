package com.stationery.store.order;

import com.stationery.store.inventory.InsufficientStockException;
import com.stationery.store.inventory.InvalidQuantityException;
import com.stationery.store.inventory.InventoryService;
import com.stationery.store.product.ProductNotFoundException;
import com.stationery.store.product.ProductService;
import com.stationery.store.product.ProductView;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.salespointframework.catalog.Product.ProductIdentifier;
import org.salespointframework.inventory.UniqueInventoryItem;
import org.salespointframework.order.Cart;
import org.salespointframework.order.Order;
import org.salespointframework.order.OrderCompletionFailure;
import org.salespointframework.useraccount.UserAccount;
import org.salespointframework.useraccount.web.LoggedIn;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.SessionAttributes;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.ResponseBody;
import jakarta.servlet.http.HttpServletResponse;
/**
 * Thin MVC controller managing the session-scoped Salespoint {@link Cart}
 * and simulated checkout flow (FR-07, FR-08, FR-09, FR-10, FR-11).
 */
@Controller
@RequestMapping("/cart")
@SessionAttributes({"cart", "cartCheckoutState"})
public class CartController {

    private final CartService cartService;
    private final OrderService orderService;
    private final ProductService productService;
    private final InventoryService inventoryService;

    public CartController(
            CartService cartService,
            OrderService orderService,
            ProductService productService,
            InventoryService inventoryService) {
        this.cartService = Objects.requireNonNull(cartService, "cartService must not be null");
        this.orderService = Objects.requireNonNull(orderService, "orderService must not be null");
        this.productService = Objects.requireNonNull(productService, "productService must not be null");
        this.inventoryService = Objects.requireNonNull(inventoryService, "inventoryService must not be null");
    }

    @ModelAttribute("cart")
    Cart initializeCart() {
        return new Cart();
    }

    @ModelAttribute("cartCheckoutState")
    CartCheckoutState initializeCheckoutState() {
        return new CartCheckoutState();
    }

    /**
     * Renders the product selection page for sales (FR-07).
     */
    @GetMapping
    @PreAuthorize("hasRole('STAFF')")
    public String viewCart(
            @RequestParam(defaultValue = "") String q,
            @ModelAttribute("cart") Cart cart,
            @ModelAttribute("cartCheckoutState") CartCheckoutState checkoutState,
            Model model) {
        populateSalesProducts(q, model);
        synchronized (checkoutState) {
            populateCartSummary(cart, checkoutState, model);
        }
        return "order/cart";
    }

    /**
     * Returns the server-rendered active product list fragment matching {@code q}
     * with current stock levels for live sales-screen synchronization (FR-07, FR-09).
     */
    @GetMapping("/products")
    @PreAuthorize("hasRole('STAFF')")
    public String salesProducts(
            @RequestParam(defaultValue = "") String q,
            Model model,
            HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
        populateSalesProducts(q, model);
        return "order/cart :: productList";
    }

    private void populateSalesProducts(String q, Model model) {
        List<ProductView> activeProducts = productService.search(q).stream()
                .filter(view -> view.details() == null || view.details().isActive())
                .toList();

        Map<String, Long> stockByProductId = new LinkedHashMap<>();
        for (UniqueInventoryItem item : inventoryService.findAllItems()) {
            stockByProductId.put(
                    item.getProduct().getId().toString(),
                    item.getQuantity().getAmount().longValueExact());
        }

        model.addAttribute("products", activeProducts);
        model.addAttribute("stockByProductId", stockByProductId);
        model.addAttribute("query", q);
    }
    /**
     * Returns current stock and active status in batch for products displayed on the sales screen (FR-07, FR-09).
     */
    @GetMapping(value = "/availability", produces = MediaType.APPLICATION_JSON_VALUE)
    @ResponseBody
    @PreAuthorize("hasRole('STAFF')")
    public Map<String, ProductAvailability> availability(
            @RequestParam(name = "productIds", required = false) List<String> productIds,
            HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
        Map<String, Long> stockByProductId = new LinkedHashMap<>();
        for (UniqueInventoryItem item : inventoryService.findAllItems()) {
            stockByProductId.put(
                    item.getProduct().getId().toString(),
                    item.getQuantity().getAmount().longValueExact());
        }

        Map<String, Boolean> activeByProductId = new LinkedHashMap<>();
        for (ProductView view : productService.search("")) {
            activeByProductId.put(
                    view.product().getId().toString(),
                    view.details() == null || view.details().isActive());
        }

        Set<String> targetIds = (productIds == null || productIds.isEmpty())
                ? activeByProductId.keySet()
                : productIds.stream()
                .filter(Objects::nonNull)
                .map(String::trim)
                .filter(id -> !id.isEmpty())
                .collect(Collectors.toCollection(LinkedHashSet::new));

        Map<String, ProductAvailability> result = new LinkedHashMap<>();
        for (String productId : targetIds) {
            boolean active = activeByProductId.getOrDefault(productId, false);
            long stock = stockByProductId.getOrDefault(productId, 0L);
            result.put(productId, new ProductAvailability(stock, active));
        }
        return result;
    }

    /** Current server-side stock quantity and active sale flag for a product. */
    public record ProductAvailability(long stock, boolean active) {}
    /**
     * Renders the dedicated shopping cart & simulated checkout page (FR-07, FR-08, FR-09).
     * Re-reads current product sale status from the server so recently discontinued items are flagged.
     */
    @GetMapping("/view")
    @PreAuthorize("hasRole('STAFF')")
    public String viewCartDetails(
            @ModelAttribute("cart") Cart cart,
            @ModelAttribute("cartCheckoutState") CartCheckoutState checkoutState,
            Model model) {
        Set<String> cartProductIds;
        synchronized (checkoutState) {
            cartProductIds = cart.stream()
                    .map(item -> item.getProduct().getId().toString())
                    .collect(Collectors.toCollection(LinkedHashSet::new));
        }
        Set<String> discontinuedProductIds = findDiscontinuedProductIds(cartProductIds);
        synchronized (checkoutState) {
            populateCartSummary(cart, checkoutState, model);
        }
        model.addAttribute("discontinuedProductIds", discontinuedProductIds);
        model.addAttribute("hasDiscontinuedItems", !discontinuedProductIds.isEmpty());
        return "order/cart-detail";
    }

    private Set<String> findDiscontinuedProductIds(Set<String> cartProductIds) {
        if (cartProductIds.isEmpty()) {
            return Set.of();
        }
        Set<String> activeProductIds = productService.search("").stream()
                .filter(view -> view.details() == null || view.details().isActive())
                .map(view -> view.product().getId().toString())
                .collect(Collectors.toSet());
        return cartProductIds.stream()
                .filter(productId -> !activeProductIds.contains(productId))
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    /**
     * Adds an active product to the session cart and rotates the checkout token (FR-07).
     */
    @PostMapping("/items")
    @PreAuthorize("hasRole('STAFF')")
    public String addItem(
            @RequestParam(defaultValue = "") String q,
            @RequestParam(name = "productId", required = false) String productId,
            @RequestParam(name = "quantity", required = false) String quantityRaw,
            @ModelAttribute("cart") Cart cart,
            @ModelAttribute("cartCheckoutState") CartCheckoutState checkoutState,
            RedirectAttributes redirectAttributes) {
        if (!q.isBlank()) {
            redirectAttributes.addAttribute("q", q);
        }
        if (productId == null || productId.isBlank()) {
            redirectAttributes.addFlashAttribute("errorMessage", "Vui lòng chọn sản phẩm.");
            return "redirect:/cart";
        }
        synchronized (checkoutState) {
            try {
                long quantity = parsePositiveQuantity(quantityRaw);
                cartService.addItem(cart, ProductIdentifier.of(productId.trim()), quantity);
                checkoutState.markCartModified();
                redirectAttributes.addFlashAttribute("successMessage", "Đã thêm sản phẩm vào giỏ hàng.");
            } catch (InsufficientStockException ex) {
                redirectAttributes.addFlashAttribute(
                        "errorMessage",
                        String.format(
                                "Không đủ tồn kho: tổng yêu cầu %d nhưng chỉ còn %d.",
                                ex.getRequestedQuantity(),
                                ex.getAvailableQuantity()));
            } catch (InvalidQuantityException | ProductDiscontinuedException | ProductNotFoundException ex) {
                redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
            }
        }
        return "redirect:/cart";
    }

    /**
     * Updates the quantity of an existing cart line and rotates the checkout token (FR-07).
     */
    @PostMapping("/items/{cartItemId}/update")
    @PreAuthorize("hasRole('STAFF')")
    public String updateItem(
            @PathVariable String cartItemId,
            @RequestParam(name = "quantity", required = false) String quantityRaw,
            @ModelAttribute("cart") Cart cart,
            @ModelAttribute("cartCheckoutState") CartCheckoutState checkoutState,
            RedirectAttributes redirectAttributes) {
        synchronized (checkoutState) {
            try {
                long quantity = parsePositiveQuantity(quantityRaw);
                cartService.updateItemQuantity(cart, cartItemId, quantity);
                checkoutState.markCartModified();
                redirectAttributes.addFlashAttribute("successMessage", "Đã cập nhật số lượng sản phẩm.");
            } catch (InsufficientStockException ex) {
                redirectAttributes.addFlashAttribute(
                        "errorMessage",
                        String.format(
                                "Không đủ tồn kho: yêu cầu %d nhưng chỉ còn %d.",
                                ex.getRequestedQuantity(),
                                ex.getAvailableQuantity()));
                if (cart.getItem(cartItemId).isPresent()) {
                    redirectAttributes.addFlashAttribute("quantityErrorItemId", cartItemId);
                }
            } catch (IllegalArgumentException ex) {
                redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
                if (cart.getItem(cartItemId).isPresent()) {
                    redirectAttributes.addFlashAttribute("quantityErrorItemId", cartItemId);
                }
            } catch (ProductDiscontinuedException | ProductNotFoundException ex) {
                redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
            }
            if (redirectAttributes.getFlashAttributes().containsKey("errorMessage")
                    && cart.getItem(cartItemId).isPresent()) {
                redirectAttributes.addFlashAttribute("quantityErrorItemId", cartItemId);
            }
        }
        return "redirect:/cart/view";
    }

    /**
     * Removes a line item from the session cart and rotates the checkout token (FR-07).
     */
    @PostMapping("/items/{cartItemId}/remove")
    @PreAuthorize("hasRole('STAFF')")
    public String removeItem(
            @PathVariable String cartItemId,
            @ModelAttribute("cart") Cart cart,
            @ModelAttribute("cartCheckoutState") CartCheckoutState checkoutState,
            RedirectAttributes redirectAttributes) {
        synchronized (checkoutState) {
            if (cart.getItem(cartItemId).isPresent()) {
                cartService.removeItem(cart, cartItemId);
                checkoutState.markCartModified();
            }
        }
        redirectAttributes.addFlashAttribute("successMessage", "Đã xóa sản phẩm khỏi giỏ hàng.");
        return "redirect:/cart/view";
    }

    /**
     * Confirms simulated checkout once per cart version under the session lock (FR-09, FR-10, FR-11).
     */
    @PostMapping("/checkout")
    @PreAuthorize("hasRole('STAFF')")
    public String checkout(
            @RequestParam(name = "paymentMethodCode", defaultValue = CashPaymentStrategy.CODE) String paymentMethodCode,
            @RequestParam(name = "checkoutToken", required = false) String checkoutToken,
            @ModelAttribute("cart") Cart cart,
            @ModelAttribute("cartCheckoutState") CartCheckoutState checkoutState,
            @LoggedIn Optional<UserAccount> currentUser,
            RedirectAttributes redirectAttributes) {
        UserAccount cashier = currentUser.orElseThrow(OrderAccessDeniedException::new);
        synchronized (checkoutState) {
            if (checkoutState.isAlreadyCompleted(checkoutToken)) {
                redirectAttributes.addFlashAttribute(
                        "successMessage", "Đơn hàng này đã được xác nhận trước đó.");
                return "redirect:/orders/" + checkoutState.getLastCompletedOrderId();
            }
            if (!checkoutState.matchesCurrent(checkoutToken)) {
                redirectAttributes.addFlashAttribute(
                        "errorMessage",
                        "Giỏ hàng đã thay đổi hoặc phiên xác nhận đã cũ. Vui lòng kiểm tra lại giỏ hàng.");
                return "redirect:/cart/view";
            }
            try {
                Order completedOrder = orderService.checkout(cart, cashier, paymentMethodCode);
                checkoutState.markCompleted(checkoutToken, completedOrder.getId());
                cartService.clear(cart);
                redirectAttributes.addFlashAttribute(
                        "successMessage", "Đã xác nhận bán hàng và cập nhật tồn kho thành công.");
                return "redirect:/orders/" + completedOrder.getId();
            } catch (InsufficientStockException ex) {
                redirectAttributes.addFlashAttribute(
                        "errorMessage",
                        String.format(
                                "Tồn kho không đủ để hoàn tất đơn hàng (yêu cầu %d, hiện còn %d). Vui lòng điều chỉnh giỏ hàng.",
                                ex.getRequestedQuantity(),
                                ex.getAvailableQuantity()));
            } catch (CartPriceChangedException ex) {
                checkoutState.markCartModified();
                redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
            } catch (EmptyCartException | ProductDiscontinuedException | ProductNotFoundException
                     | InvalidQuantityException | InvalidProductPriceException
                     | PaymentFailedException ex) {
                redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
            } catch (OrderCompletionFailure ex) {
                redirectAttributes.addFlashAttribute(
                        "errorMessage", "Không thể hoàn tất đơn hàng do tồn kho không đủ. Giao dịch đã bị từ chối.");
            } catch (ConcurrencyFailureException ex) {
                redirectAttributes.addFlashAttribute(
                        "errorMessage", "Tồn kho đang được cập nhật bởi giao dịch khác. Vui lòng thử lại.");
            }
            return "redirect:/cart/view";
        }
    }

    private void populateCartSummary(Cart cart, CartCheckoutState checkoutState, Model model) {
        long totalQuantity = cart.stream()
                .mapToLong(item -> item.getQuantity().getAmount().longValueExact())
                .sum();
        model.addAttribute("cartItems", cart.stream().toList());
        model.addAttribute("cartItemCount", totalQuantity);
        model.addAttribute("cartTotal", cartService.calculateTotal(cart));
        model.addAttribute("paymentStrategies", orderService.getAvailablePaymentStrategies());
        model.addAttribute("checkoutToken", checkoutState.getCurrentToken());
    }

    private long parsePositiveQuantity(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new InvalidQuantityException("Số lượng phải là số nguyên dương.");
        }
        try {
            long value = Long.parseLong(raw.trim());
            if (value <= 0) {
                throw new InvalidQuantityException("Số lượng phải là số nguyên dương.");
            }
            return value;
        } catch (NumberFormatException ex) {
            throw new InvalidQuantityException("Số lượng phải là số nguyên dương.");
        }
    }
}