package com.stationery.store.dashboard;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.salespointframework.useraccount.UserAccount;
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

@SpringJUnitConfig(DashboardSecurityTest.Config.class)
class DashboardSecurityTest {
    @Autowired DashboardController controller;
    @Autowired DashboardService service;

    @AfterEach
    void cleanup() {
        SecurityContextHolder.clearContext();
        reset(service);
    }

    @Test
    void managerAndStaffCanOpenTheirOwnDashboard() {
        UserAccount user = mock(UserAccount.class);
        when(service.overviewFor(user)).thenReturn(mock(DashboardView.class));
        for (String role : List.of("MANAGER", "STAFF")) {
            authenticate(role);
            assertThat(controller.overview(Optional.of(user), new ConcurrentModel())).isEqualTo("dashboard/index");
        }
        verify(service, times(2)).overviewFor(user);
    }

    @Test
    void otherRolesAreDenied() {
        authenticate("OTHER");
        assertThatThrownBy(() -> controller.overview(Optional.of(mock(UserAccount.class)), new ConcurrentModel()))
                .isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(service);
    }

    @Test
    void anonymousUserIsDenied() {
        SecurityContextHolder.clearContext();
        assertThatThrownBy(() -> controller.overview(Optional.empty(), new ConcurrentModel()))
                .isInstanceOf(AuthenticationCredentialsNotFoundException.class);
        verifyNoInteractions(service);
    }

    @Test
    void missingResolvedAccountDoesNotFallBackToAnotherAccount() {
        authenticate("STAFF");
        assertThatThrownBy(() -> controller.overview(Optional.empty(), new ConcurrentModel()))
                .isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(service);
    }

    private void authenticate(String role) {
        SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                role, "unused", List.of(new SimpleGrantedAuthority("ROLE_" + role))));
    }

    @Configuration
    @EnableMethodSecurity
    static class Config {
        @Bean DashboardService dashboardService() { return mock(DashboardService.class); }
        @Bean DashboardController dashboardController(DashboardService service) {
            return new DashboardController(service);
        }
    }
}
