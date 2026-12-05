package com.cashflow.controller;

import com.cashflow.exception.BusinessException;
import com.cashflow.repository.*;
import com.cashflow.security.SecurityUtil;
import com.cashflow.service.FinanceService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.time.LocalDate;

@Controller
@RequestMapping("/finance")
public class FinanceController {

    private final FinanceService financeService;
    private final CashAccountRepository cashAccountRepository;
    private final CashMovementRepository cashMovementRepository;
    private final ExpenseCategoryRepository expenseCategoryRepository;
    private final ExpenseRepository expenseRepository;
    private final IncomeTransactionRepository incomeRepository;

    public FinanceController(FinanceService financeService,
                             CashAccountRepository cashAccountRepository,
                             CashMovementRepository cashMovementRepository,
                             ExpenseCategoryRepository expenseCategoryRepository,
                             ExpenseRepository expenseRepository,
                             IncomeTransactionRepository incomeRepository) {
        this.financeService = financeService;
        this.cashAccountRepository = cashAccountRepository;
        this.cashMovementRepository = cashMovementRepository;
        this.expenseCategoryRepository = expenseCategoryRepository;
        this.expenseRepository = expenseRepository;
        this.incomeRepository = incomeRepository;
    }

    @GetMapping
    public String index(Model model) {
        Long bizId = SecurityUtil.currentBusinessId();
        model.addAttribute("accountsWithBalance", financeService.listAccountsWithBalance(bizId));
        model.addAttribute("activeAccounts", cashAccountRepository.findByBusinessIdAndIsActiveTrueOrderByNameAsc(bizId));
        model.addAttribute("expenseCategories", expenseCategoryRepository.findByBusinessIdOrderByNameAsc(bizId));
        model.addAttribute("incomes", incomeRepository.findAllByBusinessIdWithDetails(bizId));
        model.addAttribute("expenses", expenseRepository.findAllByBusinessIdWithDetails(bizId));
        model.addAttribute("movements", cashMovementRepository.findByBusinessIdOrderByCreatedAtDesc(bizId));
        model.addAttribute("today", LocalDate.now());
        return "finance/index";
    }

    @PostMapping("/accounts")
    public String addAccount(@RequestParam String name,
                             @RequestParam String accountType,
                             @RequestParam(defaultValue = "0") BigDecimal openingBalance,
                             RedirectAttributes ra) {
        try {
            financeService.createAccount(SecurityUtil.currentBusinessId(), SecurityUtil.currentUserId(), name, accountType, openingBalance);
            ra.addFlashAttribute("successMessage", "Akun kas/rekening berhasil ditambahkan.");
        } catch (BusinessException ex) {
            ra.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/finance";
    }

    @PostMapping("/expense-categories")
    public String addExpenseCategory(@RequestParam String name, RedirectAttributes ra) {
        try {
            financeService.createExpenseCategory(SecurityUtil.currentBusinessId(), SecurityUtil.currentUserId(), name);
            ra.addFlashAttribute("successMessage", "Kategori pengeluaran berhasil ditambahkan.");
        } catch (BusinessException ex) {
            ra.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/finance";
    }

    @PostMapping("/income")
    public String addIncome(@RequestParam Long cashAccountId,
                            @RequestParam String description,
                            @RequestParam BigDecimal amount,
                            @RequestParam(required = false) LocalDate incomeDate,
                            RedirectAttributes ra) {
        try {
            financeService.recordIncome(SecurityUtil.currentBusinessId(), SecurityUtil.currentUserId(),
                    cashAccountId, description, amount, incomeDate);
            ra.addFlashAttribute("successMessage", "Pemasukan manual berhasil dicatat.");
        } catch (BusinessException ex) {
            ra.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/finance";
    }

    @PostMapping("/expenses")
    public String addExpense(@RequestParam(required = false) Long categoryId,
                             @RequestParam Long cashAccountId,
                             @RequestParam String description,
                             @RequestParam BigDecimal amount,
                             @RequestParam(required = false) LocalDate expenseDate,
                             RedirectAttributes ra) {
        try {
            financeService.recordExpense(SecurityUtil.currentBusinessId(), SecurityUtil.currentUserId(),
                    categoryId, cashAccountId, description, amount, expenseDate);
            ra.addFlashAttribute("successMessage", "Pengeluaran berhasil dicatat.");
        } catch (BusinessException ex) {
            ra.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/finance";
    }
}
