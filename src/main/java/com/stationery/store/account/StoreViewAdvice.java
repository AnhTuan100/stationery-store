package com.stationery.store.account;

import java.security.Principal;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

/** Supplies the authenticated username to the shared store navigation. */
@ControllerAdvice
public class StoreViewAdvice {

    @ModelAttribute("signedInUsername")
    public String signedInUsername(Principal principal) {
        return principal == null ? null : principal.getName();
    }
}
