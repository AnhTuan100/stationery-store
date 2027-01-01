package com.stationery.store.dashboard;

import java.util.Optional;
import org.salespointframework.useraccount.UserAccount;
import org.salespointframework.useraccount.web.LoggedIn;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class DashboardController {

    private final DashboardService dashboard;

    public DashboardController(DashboardService dashboard) {
        this.dashboard = dashboard;
    }

    @GetMapping("/dashboard")
    @PreAuthorize("hasAnyRole('MANAGER', 'STAFF')")
    public String overview(@LoggedIn Optional<UserAccount> currentUser, Model model) {
        UserAccount user = currentUser.orElseThrow(() -> new AccessDeniedException("Bạn cần đăng nhập."));
        var overview = dashboard.overviewFor(user);
        model.addAttribute("dashboard", overview);
        model.addAttribute("stockAlerts", overview.stockAlerts());
        return "dashboard/index";
    }
}
