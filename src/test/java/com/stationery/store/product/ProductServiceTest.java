package com.stationery.store.product;

import com.stationery.store.inventory.ProductStockLock;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.List;
import org.javamoney.moneta.Money;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.salespointframework.catalog.Catalog;
import org.salespointframework.catalog.Product;
import org.salespointframework.inventory.UniqueInventory;
import org.salespointframework.inventory.UniqueInventoryItem;
import org.salespointframework.quantity.Quantity;
import org.mockito.ArgumentCaptor;
import org.springframework.data.util.Streamable;

@ExtendWith(MockitoExtension.class)
class ProductServiceTest {

    @Mock Catalog<Product> catalog;
    @Mock ProductDetailsRepository details;
    @Mock UniqueInventory<UniqueInventoryItem> inventory;
    ProductService service;

    @BeforeEach
    void setUp() {
        service = new ProductService(catalog, details, inventory, org.mockito.Mockito.mock(ProductStockLock.class),
                org.mockito.Mockito.mock(ProductSearchRepository.class));
    }

    @Test
    void createUsesSalespointCatalogAndSavesStationeryDetails() {
        ProductForm form = form("Bút bi", "5000");
        when(catalog.save(any(Product.class))).thenAnswer(call -> call.getArgument(0));
        when(details.save(any(ProductDetails.class))).thenAnswer(call -> call.getArgument(0));

        Product product = service.create(form);

        assertThat(product.getName()).isEqualTo("Bút bi");
        assertThat(product.getCategories().toList()).containsExactly("Bút");
        assertThat(product.getPrice()).isEqualTo(Money.of(5000, "VND"));
        ArgumentCaptor<UniqueInventoryItem> stocked = ArgumentCaptor.forClass(UniqueInventoryItem.class);
        verify(inventory).save(stocked.capture());
        assertThat(stocked.getValue().getQuantity()).isEqualTo(Quantity.of(0));
        verify(details).save(any(ProductDetails.class));
    }

    @Test
    void createRejectsNonPositivePriceWithoutSaving() {
        assertThatThrownBy(() -> service.create(form("Bút bi", "0")))
                .isInstanceOf(IllegalArgumentException.class);
        verify(catalog, never()).save(any());
    }

    @Test
    void searchMatchesNameOrIdCaseInsensitively() {
        Product pen = new Product("Bút bi Thiên Long", Money.of(5000, "VND"));
        Product notebook = new Product("Vở học sinh", Money.of(12000, "VND"));
        when(catalog.findAll()).thenReturn(Streamable.of(pen, notebook));
        when(details.findAllById(any())).thenReturn(List.of(
                new ProductDetails(pen.getId(), "Thiên Long", "cây")));

        assertThat(service.search("THIÊN LONG")).extracting(view -> view.product().getId())
                .containsExactly(pen.getId());
    }

    @Test
    void searchLoadsDetailsInOneBatchAndKeepsLegacyFallback() {
        Product pen = new Product("Bút bi", Money.of(5000, "VND"));
        Product notebook = new Product("Vở", Money.of(12000, "VND"));
        when(catalog.findAll()).thenReturn(Streamable.of(pen, notebook));
        when(details.findAllById(any())).thenReturn(List.of(
                new ProductDetails(pen.getId(), "Thiên Long", "cây")));

        var results = service.search("");

        assertThat(results).extracting(view -> view.product().getId()).containsExactly(pen.getId(), notebook.getId());
        assertThat(results.get(0).details().getBrand()).isEqualTo("Thiên Long");
        assertThat(results.get(1).details().getBrand()).isEqualTo("Chưa cập nhật");
        assertThat(results.get(1).details().isActive()).isTrue();
        verify(details).findAllById(List.of(pen.getId().toString(), notebook.getId().toString()));
        verify(details, never()).findById(any());
    }

    @Test
    void emptySearchResultDoesNotQueryDetails() {
        when(catalog.findAll()).thenReturn(Streamable.empty());
        assertThat(service.search("không tồn tại")).isEmpty();
        verify(details, never()).findAllById(any());
    }

    @Test
    void discontinueKeepsCatalogProductAndBlocksFutureSales() {
        Product pen = new Product("Bút bi", Money.of(5000, "VND"));
        ProductDetails record = new ProductDetails(pen.getId(), "Thiên Long", "cây");
        when(catalog.findById(pen.getId())).thenReturn(Optional.of(pen));
        when(details.findById(pen.getId().toString())).thenReturn(Optional.of(record));

        service.discontinue(pen.getId());

        assertThat(service.isAvailableForSale(pen.getId())).isFalse();
        assertThat(record.isActive()).isFalse();
        verify(catalog, never()).delete(any());
    }

    @Test
    void existingCatalogProductWithoutDetailsRemainsVisibleAndCanBeDiscontinued() {
        Product notebook = new Product("Vở học sinh", Money.of(12000, "VND"));
        when(catalog.findAll()).thenReturn(Streamable.of(notebook));
        when(catalog.findById(notebook.getId())).thenReturn(Optional.of(notebook));

        assertThat(service.search("")).singleElement()
                .satisfies(view -> assertThat(view.details().isActive()).isTrue());
        assertThat(service.isAvailableForSale(notebook.getId())).isTrue();

        service.discontinue(notebook.getId());

        ArgumentCaptor<ProductDetails> saved = ArgumentCaptor.forClass(ProductDetails.class);
        verify(details).save(saved.capture());
        assertThat(saved.getValue().isActive()).isFalse();
        assertThat(saved.getValue().getProductId()).isEqualTo(notebook.getId().toString());
    }

    @Test
    void updatePreservesProductIdentifierAndReplacesCategory() {
        Product pen = new Product("Bút cũ", Money.of(4000, "VND"));
        pen.addCategory("Cũ");
        ProductDetails record = new ProductDetails(pen.getId(), "Hãng cũ", "hộp");
        when(catalog.findById(pen.getId())).thenReturn(Optional.of(pen));
        when(details.findById(pen.getId().toString())).thenReturn(Optional.of(record));

        service.update(pen.getId(), form("Bút mới", "5000"));

        assertThat(pen.getName()).isEqualTo("Bút mới");
        assertThat(pen.getCategories().toList()).containsExactly("Bút");
        assertThat(pen.getId().toString()).isEqualTo(record.getProductId());
        assertThat(record.getBrand()).isEqualTo("Thiên Long");
    }

    private ProductForm form(String name, String price) {
        ProductForm form = new ProductForm();
        form.setName(name);
        form.setPrice(new BigDecimal(price));
        form.setCategory("Bút");
        form.setBrand("Thiên Long");
        form.setUnit("cây");
        return form;
    }
}
