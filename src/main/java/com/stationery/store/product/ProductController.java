package com.stationery.store.product;

import jakarta.validation.Valid;
import java.math.BigDecimal;
import java.util.Optional;
import org.salespointframework.catalog.Product.ProductIdentifier;
import org.salespointframework.useraccount.Role;
import org.salespointframework.useraccount.UserAccount;
import org.salespointframework.useraccount.web.LoggedIn;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.SessionAttributes;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/products")
@SessionAttributes("productCreationState")
public class ProductController {

    private final ProductService products;

    public ProductController(ProductService products) {
        this.products = products;
    }

    @ModelAttribute("productCreationState")
    ProductCreationState initializeCreationState() {
        return new ProductCreationState();
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('MANAGER', 'STAFF')")
    public String list(@RequestParam(defaultValue = "") String q,
            @RequestParam(defaultValue = "0") int page,
            @LoggedIn Optional<UserAccount> currentUser, Model model) {
        var productPage = products.searchPage(q, Math.clamp(page, 0, Integer.MAX_VALUE / 20));
        model.addAttribute("products", productPage.getContent());
        model.addAttribute("productPage", productPage);
        model.addAttribute("query", q);
        model.addAttribute("canManage", currentUser.map(user -> user.hasRole(Role.of("MANAGER"))).orElse(false));
        return "product/list";
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('MANAGER', 'STAFF')")
    public String detail(@PathVariable String id,
            @LoggedIn Optional<UserAccount> currentUser, Model model) {
        model.addAttribute("entry", products.get(ProductIdentifier.of(id)));
        model.addAttribute("canManage", currentUser.map(user -> user.hasRole(Role.of("MANAGER"))).orElse(false));
        return "product/detail";
    }

    @GetMapping("/new")
    @PreAuthorize("hasRole('MANAGER')")
    public String newForm(Model model,
            @ModelAttribute("productCreationState") ProductCreationState creationState) {
        model.addAttribute("productForm", new ProductForm());
        return renderCreationForm(model, creationState.issueToken());
    }

    @PostMapping
    @PreAuthorize("hasRole('MANAGER')")
    public String create(@Valid @ModelAttribute("productForm") ProductForm form,
            BindingResult errors,
            @RequestParam(name = "creationToken", required = false) String creationToken,
            @ModelAttribute("productCreationState") ProductCreationState creationState,
            Model model, RedirectAttributes redirect) {
        if (errors.hasErrors()) {
            String token = creationState.recognizes(creationToken) ? creationToken : creationState.issueToken();
            return renderCreationForm(model, token);
        }

        var result = creationState.submit(creationToken, () -> products.create(form));
        if (result == ProductCreationState.Result.EXPIRED) {
            model.addAttribute("creationError", "Biểu mẫu đã hết hiệu lực. Hãy kiểm tra danh mục trước khi lưu lại.");
            return renderCreationForm(model, creationState.issueToken());
        }

        redirect.addFlashAttribute("message", result == ProductCreationState.Result.CREATED
                ? "Đã thêm sản phẩm."
                : "Biểu mẫu này đã được lưu. Vui lòng mở biểu mẫu mới để thêm sản phẩm khác.");
        return "redirect:/products";
    }

    private String renderCreationForm(Model model, String token) {
        model.addAttribute("formAction", "/products");
        model.addAttribute("formTitle", "Thêm sản phẩm");
        model.addAttribute("creationToken", token);
        return "product/form";
    }

    @GetMapping("/{id}/edit")
    @PreAuthorize("hasRole('MANAGER')")
    public String editForm(@PathVariable String id, Model model) {
        ProductView view = products.get(ProductIdentifier.of(id));
        ProductForm form = new ProductForm();
        form.setName(view.product().getName());
        form.setPrice(BigDecimal.valueOf(view.product().getPrice().getNumber().longValueExact()));
        form.setCategory(view.product().getCategories().stream().findFirst().orElse(""));
        form.setBrand(view.details().getBrand());
        form.setUnit(view.details().getUnit());
        model.addAttribute("productForm", form);
        model.addAttribute("formAction", "/products/" + id);
        model.addAttribute("formTitle", "Sửa sản phẩm");
        return "product/form";
    }

    @PostMapping("/{id}")
    @PreAuthorize("hasRole('MANAGER')")
    public String update(@PathVariable String id,
            @Valid @ModelAttribute("productForm") ProductForm form,
            BindingResult errors, Model model, RedirectAttributes redirect) {
        if (errors.hasErrors()) {
            model.addAttribute("formAction", "/products/" + id);
            model.addAttribute("formTitle", "Sửa sản phẩm");
            return "product/form";
        }
        products.update(ProductIdentifier.of(id), form);
        redirect.addFlashAttribute("message", "Đã cập nhật sản phẩm.");
        return "redirect:/products";
    }

    @GetMapping("/{id}/discontinue")
    @PreAuthorize("hasRole('MANAGER')")
    public String confirmDiscontinuation(@PathVariable String id, Model model) {
        model.addAttribute("entry", products.get(ProductIdentifier.of(id)));
        return "product/confirm-discontinuation";
    }

    @PostMapping("/{id}/reactivate")
    @PreAuthorize("hasRole('MANAGER')")
    public String reactivate(@PathVariable String id, RedirectAttributes redirect) {
        products.reactivate(ProductIdentifier.of(id));
        redirect.addFlashAttribute("message", "Đã mở bán lại sản phẩm.");
        return "redirect:/products";
    }

    @PostMapping("/{id}/discontinue")
    @PreAuthorize("hasRole('MANAGER')")
    public String discontinue(@PathVariable String id, RedirectAttributes redirect) {
        products.discontinue(ProductIdentifier.of(id));
        redirect.addFlashAttribute("message", "Đã ngừng kinh doanh sản phẩm.");
        return "redirect:/products";
    }
}
