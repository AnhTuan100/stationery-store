package com.stationery.store.account;

import java.security.Principal;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

/** Supplies the authenticated username to the shared store navigation. */
@ControllerAdvice
public class StoreViewAdvice {

    @ModelAttribute("signedInUsername")
    public String signedInUsername(Principal principal) {
        return principal == null ? null : principal.getName();
    }

    @ModelAttribute("signedInRole")
    public String signedInRole(Authentication authentication) {
        if (authentication == null) {
            return null;
        }
        return authentication.getAuthorities().stream()
                .anyMatch(authority -> authority.getAuthority().equals("ROLE_MANAGER"))
                ? "Quản lý" : "Nhân viên";
    }

    @ModelAttribute("canSell")
    public boolean canSell(Authentication authentication) {
        return authentication != null && authentication.getAuthorities().stream()
                .anyMatch(authority -> authority.getAuthority().equals("ROLE_STAFF"));
    }

    @ModelAttribute("canViewReports")
    public boolean canViewReports(Authentication authentication) {
        return authentication != null && authentication.getAuthorities().stream()
                .anyMatch(authority -> authority.getAuthority().equals("ROLE_MANAGER"));
    }
}
