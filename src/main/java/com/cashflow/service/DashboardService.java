package com.cashflow.service;

import com.cashflow.entity.*;
import com.cashflow.repository.*;
import com.cashflow.security.CustomUserDetails;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;

@Service
public class DashboardService {

    private static final ZoneId JAKARTA = ZoneId.of("Asia/Jakarta");

    private final SaleRepository saleRepository;
    private final SaleItemRepository saleItemRepository;
    private final CashAccountRepository cashAccountRepository;
    private final CashMovementRepository cashMovementRepository;
    private final ExpenseRepository expenseRepository;
    private final IncomeTransactionRepository incomeRepository;
    private final ProductRepository productRepository;
    private final CustomerRepository customerRepository;
    private final ActivityLogRepository activityLogRepository;

    public DashboardService(SaleRepository saleRepository,
                            SaleItemRepository saleItemRepository,
                            CashAccountRepository cashAccountRepository,
                            CashMovementRepository cashMovementRepository,
                            ExpenseRepository expenseRepository,
                            IncomeTransactionRepository incomeRepository,
                            ProductRepository productRepository,
                            CustomerRepository customerRepository,
                            ActivityLogRepository activityLogRepository) {
        this.saleRepository = saleRepository;
        this.saleItemRepository = saleItemRepository;
        this.cashAccountRepository = cashAccountRepository;
        this.cashMovementRepository = cashMovementRepository;
        this.expenseRepository = expenseRepository;
        this.incomeRepository = incomeRepository;
        this.productRepository = productRepository;
        this.customerRepository = customerRepository;
        this.activityLogRepository = activityLogRepository;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> buildDashboardData(CustomUserDetails user, String period) {
        Long businessId = user.getBusinessId();
        LocalDate today = LocalDate.now(JAKARTA);
        LocalDate startDate = switch (period == null ? "month" : period) {
            case "today" -> today;
            case "7d" -> today.minusDays(6);
            case "year" -> today.withDayOfYear(1);
            default -> today.withDayOfMonth(1);
        };
        OffsetDateTime todayStart = today.atStartOfDay(JAKARTA).toOffsetDateTime();
        OffsetDateTime tomorrowStart = today.plusDays(1).atStartOfDay(JAKARTA).toOffsetDateTime();
        OffsetDateTime periodStart = startDate.atStartOfDay(JAKARTA).toOffsetDateTime();

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("period", period == null ? "month" : period);

        if (user.isCashier()) {
            BigDecimal mySalesToday = saleRepository.sumCompletedTotalByUserAndPeriod(businessId, user.getUserId(), todayStart, tomorrowStart);
            long myTxToday = saleRepository.countCompletedByUserAndPeriod(businessId, user.getUserId(), todayStart, tomorrowStart);
            List<Sale> myRecentSales = saleRepository.findByBusinessIdAndUserIdAndPeriod(
                    businessId, user.getUserId(), today.minusDays(30).atStartOfDay(JAKARTA).toOffsetDateTime(), tomorrowStart);
            if (myRecentSales.size() > 10) myRecentSales = myRecentSales.subList(0, 10);

            data.put("mySalesToday", mySalesToday);
            data.put("myTxToday", myTxToday);
            data.put("myRecentSales", myRecentSales);
            data.put("activeProductCount", productRepository.countByBusinessIdAndIsActiveTrue(businessId));
            return data;
        }

        // Common for Owner & Admin
        BigDecimal salesToday = saleRepository.sumCompletedTotalByPeriod(businessId, todayStart, tomorrowStart);
        BigDecimal salesPeriod = saleRepository.sumCompletedTotalByPeriod(businessId, periodStart, tomorrowStart);
        long txCountPeriod = saleRepository.countCompletedByPeriod(businessId, periodStart, tomorrowStart);
        long activeProducts = productRepository.countByBusinessIdAndIsActiveTrue(businessId);
        long lowStockCount = productRepository.countLowStockByBusinessId(businessId);
        long customerCount = customerRepository.countByBusinessId(businessId);

        List<Product> lowStockProducts = productRepository.findLowStockProducts(businessId);
        if (lowStockProducts.size() > 6) lowStockProducts = lowStockProducts.subList(0, 6);

        List<Sale> recentSales = saleRepository.findRecentByBusinessId(businessId, PageRequest.of(0, 8));
        List<Object[]> topProducts = saleItemRepository.findTopSellingProducts(businessId, periodStart, tomorrowStart, PageRequest.of(0, 5));
        List<ActivityLog> recentActivities = activityLogRepository.findRecentByBusinessId(businessId, PageRequest.of(0, 8));

        // Financial metrics
        BigDecimal totalCashIn = cashMovementRepository.sumByDirectionAndPeriod(businessId, "IN", periodStart, tomorrowStart);
        BigDecimal totalCashOut = cashMovementRepository.sumByDirectionAndPeriod(businessId, "OUT", periodStart, tomorrowStart);
        BigDecimal cogs = saleItemRepository.sumCogsByPeriod(businessId, periodStart, tomorrowStart);
        BigDecimal expensesPeriod = expenseRepository.sumByBusinessIdAndDateRange(businessId, startDate, today);
        BigDecimal manualIncomePeriod = incomeRepository.sumByBusinessIdAndDateRange(businessId, startDate, today);
        BigDecimal grossProfit = salesPeriod.subtract(cogs);
        BigDecimal netProfit = grossProfit.add(manualIncomePeriod).subtract(expensesPeriod);

        // Total cash balance across all active accounts
        List<CashAccount> accounts = cashAccountRepository.findByBusinessIdAndIsActiveTrueOrderByNameAsc(businessId);
        BigDecimal totalCashBalance = BigDecimal.ZERO;
        for (CashAccount acc : accounts) {
            BigDecimal net = cashMovementRepository.sumNetMovementByAccount(businessId, acc.getId());
            BigDecimal opening = acc.getOpeningBalance() != null ? acc.getOpeningBalance() : BigDecimal.ZERO;
            totalCashBalance = totalCashBalance.add(opening).add(net);
        }

        // 7-day sales chart data
        List<String> chartLabels = new ArrayList<>();
        List<BigDecimal> chartSales = new ArrayList<>();
        List<BigDecimal> chartExpenses = new ArrayList<>();
        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("dd MMM", new Locale("id", "ID"));
        for (int i = 6; i >= 0; i--) {
            LocalDate d = today.minusDays(i);
            OffsetDateTime ds = d.atStartOfDay(JAKARTA).toOffsetDateTime();
            OffsetDateTime de = d.plusDays(1).atStartOfDay(JAKARTA).toOffsetDateTime();
            chartLabels.add(d.format(fmt));
            chartSales.add(saleRepository.sumCompletedTotalByPeriod(businessId, ds, de));
            chartExpenses.add(expenseRepository.sumByBusinessIdAndDateRange(businessId, d, d));
        }

        data.put("salesToday", salesToday);
        data.put("salesPeriod", salesPeriod);
        data.put("txCountPeriod", txCountPeriod);
        data.put("totalCashIn", totalCashIn);
        data.put("totalCashOut", totalCashOut);
        data.put("grossProfit", grossProfit);
        data.put("netProfit", netProfit);
        data.put("totalCashBalance", totalCashBalance);
        data.put("activeProducts", activeProducts);
        data.put("lowStockCount", lowStockCount);
        data.put("customerCount", customerCount);
        data.put("lowStockProducts", lowStockProducts);
        data.put("recentSales", recentSales);
        data.put("topProducts", topProducts);
        data.put("recentActivities", recentActivities);
        data.put("chartLabels", chartLabels);
        data.put("chartSales", chartSales);
        data.put("chartExpenses", chartExpenses);
        return data;
    }
}
