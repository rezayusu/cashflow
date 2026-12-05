package com.cashflow.controller;

import com.cashflow.security.CustomUserDetails;
import com.cashflow.security.SecurityUtil;
import com.cashflow.service.DashboardService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.Map;

@Controller
public class DashboardController {

    private final DashboardService dashboardService;

    public DashboardController(DashboardService dashboardService) {
        this.dashboardService = dashboardService;
    }

    @GetMapping("/dashboard")
    public String dashboard(@RequestParam(name = "period", defaultValue = "month") String period, Model model) {
        CustomUserDetails user = SecurityUtil.currentUser();
        Map<String, Object> data = dashboardService.buildDashboardData(user, period);
        model.addAllAttributes(data);
        return "dashboard/index";
    }
}
