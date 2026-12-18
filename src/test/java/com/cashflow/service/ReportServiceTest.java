package com.cashflow.service;

import com.cashflow.entity.*;
import com.cashflow.repository.*;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class ReportServiceTest {

    @SuppressWarnings("unchecked")
    private static <T> T stub(Class<T> iface, java.util.function.Function<String, Object> handler) {
        return (T) Proxy.newProxyInstance(iface.getClassLoader(), new Class<?>[]{iface},
                (proxy, method, args) -> handler.apply(method.getName()));
    }

    @Test
    void exportPdfAndExcelShouldSucceed() {
        Business biz = new Business();
        biz.setId(2L);
        biz.setName("Cashflow Company");
        biz.setAddress("Jl. Cimahi");
        biz.setPhone("085846480489");

        User u = new User();
        u.setId(4L);
        u.setName("Ravael");
        u.setUsername("ravael_ahah");

        Sale s = new Sale();
        s.setInvoiceNumber("INV-001");
        s.setCreatedAt(OffsetDateTime.now());
        s.setUser(u);
        s.setSubtotal(BigDecimal.valueOf(100000));
        s.setDiscount(BigDecimal.ZERO);
        s.setTax(BigDecimal.valueOf(12000));
        s.setTotal(BigDecimal.valueOf(112000));
        s.setStatus("COMPLETED");

        Expense e = new Expense();
        e.setExpenseDate(LocalDate.now());
        e.setDescription("Listrik");
        e.setAmount(BigDecimal.valueOf(50000));

        Product p = new Product();
        p.setSku("KOPI-01");
        p.setName("Kopi Susu");
        p.setPurchasePrice(BigDecimal.valueOf(9000));
        p.setSellingPrice(BigDecimal.valueOf(22000));
        p.setStock(BigDecimal.valueOf(20));
        p.setMinimumStock(BigDecimal.valueOf(5));
        p.setUnit("cup");

        SaleRepository saleRepo = stub(SaleRepository.class, m -> switch (m) {
            case "findByBusinessIdAndPeriod" -> List.of(s);
            case "sumCompletedTotalByPeriod" -> BigDecimal.valueOf(112000);
            default -> null;
        });
        SaleItemRepository saleItemRepo = stub(SaleItemRepository.class, m -> BigDecimal.valueOf(40000));
        PaymentRepository payRepo = stub(PaymentRepository.class, m -> List.<Object[]>of(new Object[]{"CASH", 1L, BigDecimal.valueOf(112000)}));
        ExpenseRepository expRepo = stub(ExpenseRepository.class, m -> switch (m) {
            case "findByBusinessIdAndDateRange" -> List.of(e);
            case "sumByBusinessIdAndDateRange" -> BigDecimal.valueOf(50000);
            default -> null;
        });
        IncomeTransactionRepository incRepo = stub(IncomeTransactionRepository.class, m -> switch (m) {
            case "findByBusinessIdAndDateRange" -> List.of();
            case "sumByBusinessIdAndDateRange" -> BigDecimal.ZERO;
            default -> null;
        });
        ProductRepository prodRepo = stub(ProductRepository.class, m -> List.of(p));
        BusinessRepository bizRepo = stub(BusinessRepository.class, m -> Optional.of(biz));
        UserRepository userRepo = stub(UserRepository.class, m -> List.of(u));
        CashMovementRepository cmRepo = stub(CashMovementRepository.class, m -> List.of());
        BusinessSetting bs = new BusinessSetting();
        bs.setCurrency("IDR");
        BusinessSettingRepository settingRepo = stub(BusinessSettingRepository.class, m -> Optional.of(bs));

        ReportService svc = new ReportService(saleRepo, saleItemRepo, payRepo, expRepo, incRepo, prodRepo, bizRepo, userRepo, cmRepo, settingRepo);
        byte[] pdf = svc.exportPdf(2L, LocalDate.now().minusDays(7), LocalDate.now());
        assertNotNull(pdf);
        assertTrue(pdf.length > 500);

        byte[] xlsx = svc.exportExcel(2L, LocalDate.now().minusDays(7), LocalDate.now());
        assertNotNull(xlsx);
        assertTrue(xlsx.length > 1000);
    }
}
