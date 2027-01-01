package com.stationery.store.product;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import java.util.List;
import java.util.Optional;
import org.javamoney.moneta.Money;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.salespointframework.catalog.Product;
import org.salespointframework.useraccount.Role;
import org.salespointframework.useraccount.UserAccount;
import org.salespointframework.useraccount.web.LoggedIn;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.MethodParameter;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.authorization.AuthorizationDeniedException;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@WebMvcTest(controllers = ProductController.class)
@AutoConfigureMockMvc(addFilters = false)
@ContextConfiguration(classes = {ProductController.class, ProductControllerTest.MvcConfig.class})
class ProductControllerTest {

    @Autowired MockMvc mvc;
    @MockitoBean ProductService products;

    @BeforeEach
    void authenticateStaff() {
        authenticate("STAFF");
    }

    @AfterEach
    void clearAuthentication() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void rendersSearchResultsForStaffWithoutManagerActions() throws Exception {
        Product pen = new Product("Bút bi Thiên Long", Money.of(5000, "VND"));
        pen.addCategory("Bút");
        when(products.searchPage("bút", 0)).thenReturn(new org.springframework.data.domain.SliceImpl<>(List.of(
                new ProductView(pen, new ProductDetails(pen.getId(), "Thiên Long", "cây")))));

        mvc.perform(get("/products").param("q", "bút"))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Bút bi Thiên Long")))
                .andExpect(content().string(org.hamcrest.Matchers.not(
                        org.hamcrest.Matchers.containsString("Thêm sản phẩm"))));
    }

    @Test
    void managementFormsSubmitWithinTheApplicationContextPath() throws Exception {
        authenticate("MANAGER");
        Product pen = new Product("Bút bi", Money.of(5000, "VND"));
        when(products.get(pen.getId())).thenReturn(
                new ProductView(pen, new ProductDetails(pen.getId(), "Thiên Long", "cây")));

        mvc.perform(get("/store/products/new").contextPath("/store"))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("action=\"/store/products\"")));

        mvc.perform(get("/store/products/{id}/edit", pen.getId()).contextPath("/store"))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString(
                        "action=\"/store/products/" + pen.getId() + "\"")));
    }

    @Test
    void staffCanReadProductDetailsWithoutSalesOrManagementForms() throws Exception {
        Product pen = new Product("Bút bi Thiên Long", Money.of(5000, "VND"));
        when(products.get(pen.getId())).thenReturn(new ProductView(pen, new ProductDetails(pen.getId(), "Thiên Long", "cây")));
        mvc.perform(get("/products/" + pen.getId()))
                .andExpect(status().isOk()).andExpect(view().name("product/detail"))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Thiên Long")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString(pen.getId().toString())))
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("/cart/items"))))
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("Sửa thông tin"))));
    }

    @Test
    void managerCanReadProductDetailsAndOpenEditLink() throws Exception {
        authenticate("MANAGER");
        Product pen = new Product("Bút bi", Money.of(5000, "VND"));
        when(products.get(pen.getId())).thenReturn(new ProductView(pen, new ProductDetails(pen.getId(), "Thiên Long", "cây")));
        mvc.perform(get("/products/" + pen.getId())).andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("/products/" + pen.getId() + "/edit")))
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("/cart/items"))));
    }

    @Test
    void missingProductDetailsReturnNotFound() throws Exception {
        when(products.get(org.salespointframework.catalog.Product.ProductIdentifier.of("missing")))
                .thenThrow(new ProductNotFoundException());
        mvc.perform(get("/products/missing")).andExpect(status().isNotFound());
    }

    @Test
    void rejectsInvalidPriceOnProductForm() throws Exception {
        authenticate("MANAGER");
        mvc.perform(post("/products")
                        .param("name", "Bút bi")
                        .param("price", "0")
                        .param("category", "Bút")
                        .param("brand", "Thiên Long")
                        .param("unit", "cây"))
                .andExpect(status().isOk())
                .andExpect(view().name("product/form"))
                .andExpect(model().attributeHasFieldErrors("productForm", "price"));

        verify(products, never()).create(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void staffCannotOpenManagementForm() throws Exception {
        assertThatThrownBy(() -> mvc.perform(get("/products/new")))
                .hasCauseInstanceOf(AuthorizationDeniedException.class);
    }

    @Test
    void staffCannotSubmitProductChanges() throws Exception {
        assertThatThrownBy(() -> mvc.perform(post("/products")
                .param("name", "Bút bi")
                .param("price", "5000")
                .param("category", "Bút")
                .param("brand", "Thiên Long")
                .param("unit", "cây")))
                .hasCauseInstanceOf(AuthorizationDeniedException.class);
        assertThatThrownBy(() -> mvc.perform(post("/products/abc/discontinue")))
                .hasCauseInstanceOf(AuthorizationDeniedException.class);
        verify(products, never()).create(org.mockito.ArgumentMatchers.any());
        verify(products, never()).discontinue(org.mockito.ArgumentMatchers.any());
    }

    private void authenticate(String role) {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(role.toLowerCase(), "n/a",
                        List.of(new SimpleGrantedAuthority("ROLE_" + role))));
    }

    @Configuration
    @EnableMethodSecurity
    static class MvcConfig implements WebMvcConfigurer {
        @Override
        public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
            resolvers.add(new HandlerMethodArgumentResolver() {
                @Override
                public boolean supportsParameter(MethodParameter parameter) {
                    return parameter.hasParameterAnnotation(LoggedIn.class);
                }

                @Override
                public Object resolveArgument(MethodParameter parameter,
                        ModelAndViewContainer mavContainer, NativeWebRequest webRequest,
                        WebDataBinderFactory binderFactory) {
                    UserAccount staff = mock(UserAccount.class);
                    boolean manager = SecurityContextHolder.getContext().getAuthentication().getAuthorities()
                            .stream().anyMatch(authority -> authority.getAuthority().equals("ROLE_MANAGER"));
                    when(staff.hasRole(Role.of("MANAGER"))).thenReturn(manager);
                    return Optional.of(staff);
                }
            });
        }
    }
}
