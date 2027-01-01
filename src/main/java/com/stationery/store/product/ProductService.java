package com.stationery.store.product;

import com.stationery.store.inventory.ProductStockLock;
import java.math.BigDecimal;
import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.javamoney.moneta.Money;
import org.salespointframework.catalog.Catalog;
import org.salespointframework.catalog.Product;
import org.salespointframework.catalog.Product.ProductIdentifier;
import org.salespointframework.inventory.UniqueInventory;
import org.salespointframework.inventory.UniqueInventoryItem;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Slice;
import org.springframework.data.domain.SliceImpl;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class ProductService {

    private static final String ACCENT_MARKS = "[\u0300-\u036f]";
    private static final Pattern ACCENTS = Pattern.compile(ACCENT_MARKS);

    private final ProductStockLock productStockLock;
    private final Catalog<Product> catalog;
    private final ProductSearchRepository searchRepository;
    private final ProductDetailsRepository detailsRepository;
    private final UniqueInventory<UniqueInventoryItem> inventory;

    public ProductService(Catalog<Product> catalog, ProductDetailsRepository detailsRepository,
            UniqueInventory<UniqueInventoryItem> inventory, ProductStockLock productStockLock,
            ProductSearchRepository searchRepository) {
        this.searchRepository = searchRepository;
        this.productStockLock = productStockLock;
        this.catalog = catalog;
        this.detailsRepository = detailsRepository;
        this.inventory = inventory;
    }

    public List<ProductView> search(String query) {
        String term = query == null ? "" : foldName(query.strip());
        var matching = catalog.findAll().stream()
                .filter(product -> term.isEmpty()
                        || foldName(product.getName()).contains(term)
                        || product.getId().toString().toLowerCase(Locale.ROOT).contains(term))
                .toList();
        return productViews(matching);
    }

    public Slice<ProductView> searchPage(String query, int page) {
        String term = (query == null ? "" : foldName(query.strip()))
                .replace("!", "!!").replace("%", "!%").replace("_", "!_");
        var matches = searchRepository.search("%" + term + "%", ACCENT_MARKS,
                PageRequest.of(page, 20, Sort.by("name", "id")));
        return new SliceImpl<>(productViews(matches.getContent()), matches.getPageable(), matches.hasNext());
    }

    private static String foldName(String name) {
        String decomposed = Normalizer.normalize(name.toLowerCase(Locale.ROOT), Normalizer.Form.NFD);
        return ACCENTS.matcher(decomposed).replaceAll("").replace('đ', 'd');
    }

    private List<ProductView> productViews(List<Product> matching) {
        if (matching.isEmpty()) return List.of();
        var ids = matching.stream().map(product -> product.getId().toString()).toList();
        var detailsById = detailsRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(ProductDetails::getProductId, details -> details));
        return matching.stream().map(product -> {
            var details = detailsById.get(product.getId().toString());
            return new ProductView(product, details != null ? details
                    : new ProductDetails(product.getId(), "Chưa cập nhật", "cái"));
        }).toList();
    }

    public ProductView get(ProductIdentifier id) {
        Product product = catalog.findById(id)
                .orElseThrow(ProductNotFoundException::new);
        ProductDetails details = detailsFor(product);
        return new ProductView(product, details);
    }

    public boolean isAvailableForSale(ProductIdentifier id) {
        return catalog.findById(id).isPresent()
                && detailsRepository.findById(id.toString()).map(ProductDetails::isActive).orElse(true);
    }

    @Transactional
    public Product create(ProductForm form) {
        validate(form);
        Product product = new Product(form.getName().strip(), Money.of(form.getPrice(), "VND"));
        product.addCategory(form.getCategory().strip());
        Product saved = catalog.save(product);
        inventory.save(new UniqueInventoryItem(saved, saved.createQuantity(0)));
        detailsRepository.save(new ProductDetails(saved.getId(), form.getBrand().strip(), form.getUnit().strip()));
        return saved;
    }

    @Transactional
    public void update(ProductIdentifier id, ProductForm form) {
        validate(form);
        productStockLock.lockProduct(id);
        ProductView view = get(id);
        Product product = view.product();
        product.setName(form.getName().strip());
        product.setPrice(Money.of(form.getPrice(), "VND"));
        product.getCategories().toList().forEach(product::removeCategory);
        product.addCategory(form.getCategory().strip());
        view.details().update(form.getBrand().strip(), form.getUnit().strip());
        catalog.save(product);
        detailsRepository.save(view.details());
    }

    @Transactional
    public void discontinue(ProductIdentifier id) {
        productStockLock.lockProduct(id);
        ProductView view = get(id);
        view.details().discontinue();
        detailsRepository.save(view.details());
    }

    @Transactional
    public void reactivate(ProductIdentifier id) {
        productStockLock.lockProduct(id);
        ProductDetails details = get(id).details();
        details.reactivate();
        detailsRepository.save(details);
    }

    private ProductDetails detailsFor(Product product) {
        // Products created before this feature have no stationery-specific row yet.
        return detailsRepository.findById(product.getId().toString())
                .orElseGet(() -> new ProductDetails(product.getId(), "Chưa cập nhật", "cái"));
    }

    private void validate(ProductForm form) {
        Objects.requireNonNull(form, "form");
        if (form.getName() == null || form.getName().isBlank()
                || form.getCategory() == null || form.getCategory().isBlank()
                || form.getBrand() == null || form.getBrand().isBlank()
                || form.getUnit() == null || form.getUnit().isBlank()
                || form.getPrice() == null || form.getPrice().compareTo(BigDecimal.ZERO) <= 0
                || form.getPrice().scale() > 0) {
            throw new IllegalArgumentException("Thông tin sản phẩm không hợp lệ.");
        }
    }
}
