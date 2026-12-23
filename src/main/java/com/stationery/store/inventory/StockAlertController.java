package com.stationery.store.inventory;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class StockAlertController {
    private final StockAlertService alerts;

    public StockAlertController(StockAlertService alerts) { this.alerts = alerts; }

    @GetMapping("/inventory/alerts")
    @PreAuthorize("hasAnyRole('MANAGER', 'STAFF')")
    public String list(Model model) {
        model.addAttribute("stockAlerts", alerts.current());
        return "inventory/alerts";
    }
}
