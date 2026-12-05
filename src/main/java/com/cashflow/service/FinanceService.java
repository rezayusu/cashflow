package com.cashflow.service;

import com.cashflow.entity.*;
import com.cashflow.exception.BusinessException;
import com.cashflow.repository.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

@Service
public class FinanceService {

    private static final Set<String> VALID_ACCOUNT_TYPES = Set.of("CASH", "BANK", "EWALLET");

    private final BusinessRepository businessRepository;
    private final UserRepository userRepository;
    private final CashAccountRepository cashAccountRepository;
    private final CashMovementRepository cashMovementRepository;
    private final ExpenseCategoryRepository expenseCategoryRepository;
    private final ExpenseRepository expenseRepository;
    private final IncomeTransactionRepository incomeRepository;
    private final ActivityLogService activityLogService;

    public FinanceService(BusinessRepository businessRepository,
                          UserRepository userRepository,
                          CashAccountRepository cashAccountRepository,
                          CashMovementRepository cashMovementRepository,
                          ExpenseCategoryRepository expenseCategoryRepository,
                          ExpenseRepository expenseRepository,
                          IncomeTransactionRepository incomeRepository,
                          ActivityLogService activityLogService) {
        this.businessRepository = businessRepository;
        this.userRepository = userRepository;
        this.cashAccountRepository = cashAccountRepository;
        this.cashMovementRepository = cashMovementRepository;
        this.expenseCategoryRepository = expenseCategoryRepository;
        this.expenseRepository = expenseRepository;
        this.incomeRepository = incomeRepository;
        this.activityLogService = activityLogService;
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> listAccountsWithBalance(Long businessId) {
        List<CashAccount> accounts = cashAccountRepository.findByBusinessIdOrderByNameAsc(businessId);
        List<Map<String, Object>> res = new ArrayList<>();
        for (CashAccount acc : accounts) {
            BigDecimal net = cashMovementRepository.sumNetMovementByAccount(businessId, acc.getId());
            BigDecimal opening = acc.getOpeningBalance() != null ? acc.getOpeningBalance() : BigDecimal.ZERO;
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("account", acc);
            m.put("balance", opening.add(net));
            res.add(m);
        }
        return res;
    }

    @Transactional
    public CashAccount createAccount(Long businessId, Long userId, String name, String accountType, BigDecimal openingBalance) {
        String cleanName = name == null ? "" : name.trim();
        if (cleanName.isEmpty()) throw new BusinessException("Nama akun wajib diisi.");
        String type = accountType != null ? accountType.trim().toUpperCase() : "CASH";
        if (!VALID_ACCOUNT_TYPES.contains(type)) throw new BusinessException("Jenis akun tidak valid.");
        BigDecimal opening = openingBalance != null && openingBalance.compareTo(BigDecimal.ZERO) >= 0 ? openingBalance : BigDecimal.ZERO;

        CashAccount acc = new CashAccount();
        acc.setBusiness(businessRepository.getReferenceById(businessId));
        acc.setName(cleanName);
        acc.setAccountType(type);
        acc.setOpeningBalance(opening);
        acc.setIsActive(true);
        acc = cashAccountRepository.save(acc);

        activityLogService.log(businessId, userId, "CREATE_CASH_ACCOUNT", "Buat akun kas: " + cleanName + " (" + type + ")");
        return acc;
    }

    @Transactional
    public void createExpenseCategory(Long businessId, Long userId, String name) {
        String clean = name == null ? "" : name.trim();
        if (clean.isEmpty()) throw new BusinessException("Nama kategori pengeluaran wajib diisi.");
        if (expenseCategoryRepository.existsByBusinessIdAndNameIgnoreCase(businessId, clean)) {
            throw new BusinessException("Kategori pengeluaran sudah ada.");
        }
        ExpenseCategory ec = new ExpenseCategory();
        ec.setBusiness(businessRepository.getReferenceById(businessId));
        ec.setName(clean);
        expenseCategoryRepository.save(ec);
        activityLogService.log(businessId, userId, "CREATE_EXPENSE_CATEGORY", "Kategori pengeluaran: " + clean);
    }

    @Transactional
    public void recordIncome(Long businessId, Long userId, Long cashAccountId, String description, BigDecimal amount, LocalDate date) {
        if (description == null || description.isBlank()) throw new BusinessException("Keterangan pemasukan wajib diisi.");
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) throw new BusinessException("Nominal harus lebih dari 0.");

        CashAccount acc = cashAccountRepository.findByIdAndBusinessId(cashAccountId, businessId)
                .filter(a -> Boolean.TRUE.equals(a.getIsActive()))
                .orElseThrow(() -> new BusinessException("Akun kas tidak valid."));

        Business business = businessRepository.getReferenceById(businessId);
        IncomeTransaction inc = new IncomeTransaction();
        inc.setBusiness(business);
        inc.setUser(userRepository.getReferenceById(userId));
        inc.setCashAccount(acc);
        inc.setDescription(description.trim());
        inc.setAmount(amount);
        inc.setIncomeDate(date != null ? date : LocalDate.now());
        inc = incomeRepository.saveAndFlush(inc);

        CashMovement cm = new CashMovement();
        cm.setBusiness(business);
        cm.setCashAccount(acc);
        cm.setDirection("IN");
        cm.setAmount(amount);
        cm.setIncome(inc);
        cm.setDescription("Pemasukan: " + inc.getDescription());
        cashMovementRepository.save(cm);

        activityLogService.log(businessId, userId, "RECORD_INCOME", "Pemasukan Rp " + amount.toPlainString() + " - " + inc.getDescription());
    }

    @Transactional
    public void recordExpense(Long businessId, Long userId, Long categoryId, Long cashAccountId, String description, BigDecimal amount, LocalDate date) {
        if (description == null || description.isBlank()) throw new BusinessException("Keterangan pengeluaran wajib diisi.");
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) throw new BusinessException("Nominal harus lebih dari 0.");

        CashAccount acc = cashAccountRepository.findByIdAndBusinessId(cashAccountId, businessId)
                .filter(a -> Boolean.TRUE.equals(a.getIsActive()))
                .orElseThrow(() -> new BusinessException("Akun kas tidak valid."));

        ExpenseCategory cat = null;
        if (categoryId != null) {
            cat = expenseCategoryRepository.findByIdAndBusinessId(categoryId, businessId)
                    .orElseThrow(() -> new BusinessException("Kategori pengeluaran tidak ditemukan."));
        }

        Business business = businessRepository.getReferenceById(businessId);
        Expense exp = new Expense();
        exp.setBusiness(business);
        exp.setUser(userRepository.getReferenceById(userId));
        exp.setCategory(cat);
        exp.setCashAccount(acc);
        exp.setDescription(description.trim());
        exp.setAmount(amount);
        exp.setExpenseDate(date != null ? date : LocalDate.now());
        exp = expenseRepository.saveAndFlush(exp);

        CashMovement cm = new CashMovement();
        cm.setBusiness(business);
        cm.setCashAccount(acc);
        cm.setDirection("OUT");
        cm.setAmount(amount);
        cm.setExpense(exp);
        cm.setDescription("Pengeluaran: " + exp.getDescription());
        cashMovementRepository.save(cm);

        activityLogService.log(businessId, userId, "RECORD_EXPENSE", "Pengeluaran Rp " + amount.toPlainString() + " - " + exp.getDescription());
    }
}
