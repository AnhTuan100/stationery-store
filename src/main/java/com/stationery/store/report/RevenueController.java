package com.stationery.store.report;

import java.time.DateTimeException;
import java.time.Year;
import java.time.YearMonth;
import org.salespointframework.time.BusinessTime;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

@Controller
public class RevenueController {
    private final RevenueService revenue;
    private final BusinessTime businessTime;

    public RevenueController(RevenueService revenue, BusinessTime businessTime) {
        this.revenue = revenue;
        this.businessTime = businessTime;
    }

    @GetMapping("/reports/revenue")
    @PreAuthorize("hasRole('MANAGER')")
    public String view(@RequestParam(defaultValue = "day") String group,
            @RequestParam(required = false) String period, Model model) {
        boolean monthly = "month".equals(group);
        String selected = period == null || period.isBlank()
                ? (monthly ? Year.from(businessTime.getTime()).toString()
                        : YearMonth.from(businessTime.getTime()).toString())
                : period.strip();
        model.addAttribute("group", monthly ? "month" : "day");
        model.addAttribute("period", selected);
        if (!"day".equals(group) && !monthly) {
            model.addAttribute("errorMessage", "Vui lòng chọn thống kê theo ngày hoặc theo tháng.");
            return "report/revenue";
        }
        try {
            model.addAttribute("report", monthly ? revenue.byMonth(Year.parse(selected))
                    : revenue.byDay(YearMonth.parse(selected)));
        } catch (DateTimeException | IllegalArgumentException ex) {
            model.addAttribute("periodError", monthly
                    ? "Vui lòng nhập năm từ 2000 đến 2100."
                    : "Vui lòng chọn tháng hợp lệ, trong các năm từ 2000 đến 2100.");
        }
        return "report/revenue";
    }
}
