package com.stationery.store.dashboard;

import com.stationery.store.inventory.StockAlertService;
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
    private final StockAlertService stockAlerts;

    public DashboardController(DashboardService dashboard, StockAlertService stockAlerts) {
        this.dashboard = dashboard;
        this.stockAlerts = stockAlerts;
    }

    @GetMapping("/dashboard")
    @PreAuthorize("hasAnyRole('MANAGER', 'STAFF')")
    public String overview(@LoggedIn Optional<UserAccount> currentUser, Model model) {
        UserAccount user = currentUser.orElseThrow(() -> new AccessDeniedException("Bạn cần đăng nhập."));
        model.addAttribute("dashboard", dashboard.overviewFor(user));
        model.addAttribute("stockAlerts", stockAlerts.current());
        return "dashboard/index";
    }
}
