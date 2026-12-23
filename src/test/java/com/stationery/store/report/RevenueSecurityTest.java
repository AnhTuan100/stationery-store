package com.stationery.store.report;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.time.YearMonth;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.salespointframework.time.BusinessTime;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.ui.ConcurrentModel;

@SpringJUnitConfig(RevenueSecurityTest.Config.class)
class RevenueSecurityTest {
    @Autowired RevenueController controller;
    @Autowired RevenueService service;

    @AfterEach
    void cleanup() { SecurityContextHolder.clearContext(); reset(service); }

    @Test
    void managerCanReadRevenue() {
        authenticate("MANAGER");
        assertThat(controller.view("day", "2026-12", new ConcurrentModel())).isEqualTo("report/revenue");
        verify(service).byDay(YearMonth.of(2026, 12));
    }

    @Test
    void staffCannotReadStoreRevenue() {
        authenticate("STAFF");
        assertThatThrownBy(() -> controller.view("day", "2026-12", new ConcurrentModel()))
                .isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(service);
    }

    @Test
    void anonymousUserCannotReadRevenue() {
        assertThatThrownBy(() -> controller.view("day", "2026-12", new ConcurrentModel()))
                .isInstanceOf(AuthenticationCredentialsNotFoundException.class);
        verifyNoInteractions(service);
    }

    private void authenticate(String role) {
        SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                role, "unused", List.of(new SimpleGrantedAuthority("ROLE_" + role))));
    }

    @Configuration
    @EnableMethodSecurity
    static class Config {
        @Bean RevenueService revenueService() { return mock(RevenueService.class); }
        @Bean RevenueController revenueController(RevenueService service) {
            return new RevenueController(service, mock(BusinessTime.class));
        }
    }
}
