package com.cashflow.service;

import com.cashflow.entity.*;
import com.cashflow.repository.*;
import com.lowagie.text.*;
import com.lowagie.text.Font;
import com.lowagie.text.Image;
import com.lowagie.text.Rectangle;
import com.lowagie.text.pdf.*;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.List;

@Service
public class ReportService {

    private static final ZoneId JAKARTA = ZoneId.of("Asia/Jakarta");
    private static final Locale ID_LOCALE = new Locale("id", "ID");

    // Palet warna PDF (serasi dengan identitas CASHFLOW)
    private static final Color PDF_BLUE = new Color(37, 99, 235);
    private static final Color PDF_NAVY = new Color(30, 58, 138);
    private static final Color PDF_DARK = new Color(15, 23, 42);
    private static final Color PDF_MUTED = new Color(100, 116, 139);
    private static final Color PDF_BORDER = new Color(226, 232, 240);
    private static final Color PDF_ZEBRA = new Color(248, 250, 252);
    private static final Color PDF_BLUE_BG = new Color(239, 246, 255);
    private static final Color PDF_GREEN = new Color(22, 163, 74);
    private static final Color PDF_GREEN_BG = new Color(240, 253, 244);
    private static final Color PDF_RED = new Color(220, 38, 38);

    private final SaleRepository saleRepository;
    private final SaleItemRepository saleItemRepository;
    private final PaymentRepository paymentRepository;
    private final ExpenseRepository expenseRepository;
    private final IncomeTransactionRepository incomeRepository;
    private final ProductRepository productRepository;
    private final BusinessRepository businessRepository;
    private final UserRepository userRepository;
    private final CashMovementRepository cashMovementRepository;
    private final BusinessSettingRepository settingRepository;

    @Value("${cashflow.upload-dir:uploads}")
    private String uploadDir;

    @org.springframework.beans.factory.annotation.Autowired
    public ReportService(SaleRepository saleRepository,
                         SaleItemRepository saleItemRepository,
                         PaymentRepository paymentRepository,
                         ExpenseRepository expenseRepository,
                         IncomeTransactionRepository incomeRepository,
                         ProductRepository productRepository,
                         BusinessRepository businessRepository,
                         UserRepository userRepository,
                         CashMovementRepository cashMovementRepository,
                         BusinessSettingRepository settingRepository) {
        this.saleRepository = saleRepository;
        this.saleItemRepository = saleItemRepository;
        this.paymentRepository = paymentRepository;
        this.expenseRepository = expenseRepository;
        this.incomeRepository = incomeRepository;
        this.productRepository = productRepository;
        this.businessRepository = businessRepository;
        this.userRepository = userRepository;
        this.cashMovementRepository = cashMovementRepository;
        this.settingRepository = settingRepository;
    }

    private String resolveCurrencyCode(Long businessId) {
        if (settingRepository == null) return "IDR";
        return settingRepository.findByBusinessId(businessId)
                .map(s -> com.cashflow.util.CurrencyUtil.normalizeCode(s.getCurrency()))
                .orElse("IDR");
    }

    private String formatCurrency(Object value, String symbol, NumberFormat nf) {
        BigDecimal num = value instanceof BigDecimal bd ? bd : BigDecimal.ZERO;
        return symbol + " " + nf.format(num);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> buildReport(Long businessId, LocalDate startDate, LocalDate endDate) {
        LocalDate end = endDate != null ? endDate : LocalDate.now(JAKARTA);
        LocalDate start = startDate != null ? startDate : end.withDayOfMonth(1);
        OffsetDateTime startDt = start.atStartOfDay(JAKARTA).toOffsetDateTime();
        OffsetDateTime endDt = end.plusDays(1).atStartOfDay(JAKARTA).toOffsetDateTime();

        List<Sale> sales = saleRepository.findByBusinessIdAndPeriod(businessId, startDt, endDt);
        List<IncomeTransaction> incomes = incomeRepository.findByBusinessIdAndDateRange(businessId, start, end);
        List<Expense> expenses = expenseRepository.findByBusinessIdAndDateRange(businessId, start, end);
        List<Product> products = productRepository.findAllByBusinessIdWithCategory(businessId);
        List<Object[]> paymentSummary = paymentRepository.summarizeByMethodAndPeriod(businessId, startDt, endDt);

        BigDecimal totalSales = saleRepository.sumCompletedTotalByPeriod(businessId, startDt, endDt);
        BigDecimal totalCogs = saleItemRepository.sumCogsByPeriod(businessId, startDt, endDt);
        BigDecimal totalManualIncome = incomeRepository.sumByBusinessIdAndDateRange(businessId, start, end);
        BigDecimal totalExpenses = expenseRepository.sumByBusinessIdAndDateRange(businessId, start, end);
        BigDecimal grossProfit = totalSales.subtract(totalCogs);
        BigDecimal netProfit = grossProfit.add(totalManualIncome).subtract(totalExpenses);

        // Statistik khusus QRIS dari paymentSummary
        long qrisCount = 0L;
        BigDecimal qrisTotal = BigDecimal.ZERO;
        long totalPaymentCount = 0L;
        for (Object[] ps : paymentSummary) {
            String method = String.valueOf(ps[0]);
            long cnt = ps[1] instanceof Number n ? n.longValue() : 0L;
            BigDecimal amt = ps[2] instanceof BigDecimal b ? b : BigDecimal.ZERO;
            totalPaymentCount += cnt;
            if ("QRIS".equalsIgnoreCase(method)) {
                qrisCount += cnt;
                qrisTotal = qrisTotal.add(amt);
            }
        }

        // Total transaksi per akun pengguna (semua akun: Owner, Admin, Cashier)
        Map<Long, Map<String, Object>> userStatsMap = new LinkedHashMap<>();
        List<User> allUsers = userRepository.findByBusinessIdOrderByCreatedAtDesc(businessId);
        if (allUsers != null) {
            for (User u : allUsers) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("name", u.getName());
                m.put("username", u.getUsername());
                m.put("role", u.getRole() != null ? u.getRole().getName() : "-");
                m.put("count", 0L);
                m.put("total", BigDecimal.ZERO);
                userStatsMap.put(u.getId(), m);
            }
        }
        for (Sale s : sales) {
            if (!"COMPLETED".equals(s.getStatus())) continue;
            Long uid = (s.getUser() != null && s.getUser().getId() != null) ? s.getUser().getId() : -1L;
            Map<String, Object> st = userStatsMap.computeIfAbsent(uid, k -> {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("name", s.getUser() != null ? s.getUser().getName() : "Unknown");
                m.put("username", s.getUser() != null ? s.getUser().getUsername() : "-");
                m.put("role", s.getUser() != null && s.getUser().getRole() != null ? s.getUser().getRole().getName() : "-");
                m.put("count", 0L);
                m.put("total", BigDecimal.ZERO);
                return m;
            });
            st.put("count", (Long) st.get("count") + 1);
            st.put("total", ((BigDecimal) st.get("total")).add(s.getTotal()));
        }

        // Total transaksi per akun kas / rekening (Kas Utama, DANA, BCA, dll.)
        Map<String, Map<String, Object>> cashAccStatsMap = new LinkedHashMap<>();
        List<CashMovement> movements = cashMovementRepository.findByBusinessIdAndPeriod(businessId, startDt, endDt);
        if (movements != null) {
            for (CashMovement cm : movements) {
                String accName = cm.getCashAccount() != null ? cm.getCashAccount().getName() : "Lainnya";
                String accType = cm.getCashAccount() != null ? cm.getCashAccount().getAccountType() : "-";
                Map<String, Object> st = cashAccStatsMap.computeIfAbsent(accName, k -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("name", k);
                    m.put("type", accType);
                    m.put("count", 0L);
                    m.put("totalIn", BigDecimal.ZERO);
                    m.put("totalOut", BigDecimal.ZERO);
                    return m;
                });
                st.put("count", (Long) st.get("count") + 1);
                if ("IN".equalsIgnoreCase(cm.getDirection())) {
                    st.put("totalIn", ((BigDecimal) st.get("totalIn")).add(cm.getAmount()));
                } else {
                    st.put("totalOut", ((BigDecimal) st.get("totalOut")).add(cm.getAmount()));
                }
            }
        }

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("startDate", start);
        data.put("endDate", end);
        data.put("sales", sales);
        data.put("incomes", incomes);
        data.put("expenses", expenses);
        data.put("products", products);
        data.put("paymentSummary", paymentSummary);
        data.put("qrisCount", qrisCount);
        data.put("qrisTotal", qrisTotal);
        data.put("totalPaymentCount", totalPaymentCount);
        data.put("cashierStats", new ArrayList<>(userStatsMap.values()));
        data.put("cashAccountStats", new ArrayList<>(cashAccStatsMap.values()));
        data.put("totalSales", totalSales);
        data.put("totalCogs", totalCogs);
        data.put("totalManualIncome", totalManualIncome);
        data.put("totalExpenses", totalExpenses);
        data.put("grossProfit", grossProfit);
        data.put("netProfit", netProfit);
        return data;
    }

    /* =====================================================================
       EKSPOR PDF PROFESIONAL (DENGAN LOGO PERUSAHAAN)
       ===================================================================== */

    @Transactional(readOnly = true)
    @SuppressWarnings("unchecked")
    public byte[] exportPdf(Long businessId, LocalDate startDate, LocalDate endDate) {
        Map<String, Object> r = buildReport(businessId, startDate, endDate);
        Business biz = businessRepository.findById(businessId).orElse(null);
        String bizName = biz != null && biz.getName() != null ? biz.getName() : "CASHFLOW";
        String bizAddress = biz != null && biz.getAddress() != null ? biz.getAddress() : "";
        String bizPhone = biz != null && biz.getPhone() != null ? biz.getPhone() : "";

        String currencyCode = resolveCurrencyCode(businessId);
        String curSym = com.cashflow.util.CurrencyUtil.symbolOf(currencyCode);
        NumberFormat numFmt = NumberFormat.getNumberInstance(ID_LOCALE);
        numFmt.setMaximumFractionDigits(0);
        java.util.function.Function<Object, String> rpFmt = v -> formatCurrency(v, curSym, numFmt);
        DateTimeFormatter dateFmt = DateTimeFormatter.ofPattern("dd MMM yyyy", ID_LOCALE);
        DateTimeFormatter dtf = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
        String periodText = ((LocalDate) r.get("startDate")).format(dateFmt) + " – " + ((LocalDate) r.get("endDate")).format(dateFmt);
        String printedAt = OffsetDateTime.now(JAKARTA).format(dtf) + " WIB";

        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        Document doc = new Document(PageSize.A4, 36, 36, 36, 48);
        PdfWriter writer = PdfWriter.getInstance(doc, baos);
        writer.setPageEvent(new FooterPageEvent(bizName, printedAt));
        doc.open();

        Font fBizName = new Font(Font.HELVETICA, 15, Font.BOLD, PDF_DARK);
        Font fReportTitle = new Font(Font.HELVETICA, 11, Font.BOLD, PDF_BLUE);
        Font fSub = new Font(Font.HELVETICA, 8.5f, Font.NORMAL, PDF_MUTED);
        Font fH2 = new Font(Font.HELVETICA, 10.5f, Font.BOLD, PDF_NAVY);
        Font fTh = new Font(Font.HELVETICA, 8.5f, Font.BOLD, Color.WHITE);
        Font fTd = new Font(Font.HELVETICA, 8.5f, Font.NORMAL, PDF_DARK);
        Font fTdBold = new Font(Font.HELVETICA, 8.5f, Font.BOLD, PDF_DARK);
        Font fTdMuted = new Font(Font.HELVETICA, 8f, Font.NORMAL, PDF_MUTED);
        Font fGreenBold = new Font(Font.HELVETICA, 9.5f, Font.BOLD, PDF_GREEN);
        Font fRedBold = new Font(Font.HELVETICA, 8.5f, Font.BOLD, PDF_RED);
        Font fKpiLabel = new Font(Font.HELVETICA, 7.5f, Font.BOLD, PDF_MUTED);
        Font fKpiVal = new Font(Font.HELVETICA, 11.5f, Font.BOLD, PDF_DARK);
        Font fKpiGreen = new Font(Font.HELVETICA, 11.5f, Font.BOLD, PDF_GREEN);
        Font fKpiRed = new Font(Font.HELVETICA, 11.5f, Font.BOLD, PDF_RED);

        // 1. KOP PERUSAHAAN (Logo + Identitas Usaha + Info Periode)
        Image logoImg = loadBusinessLogo(biz != null ? biz.getLogo() : null);
        PdfPTable header = new PdfPTable(logoImg != null ? new float[]{1.2f, 4.3f, 2.8f} : new float[]{5.5f, 2.8f});
        header.setWidthPercentage(100);
        header.setSpacingAfter(8);

        if (logoImg != null) {
            logoImg.scaleToFit(54, 54);
            PdfPCell logoCell = new PdfPCell(logoImg, false);
            logoCell.setBorder(Rectangle.NO_BORDER);
            logoCell.setVerticalAlignment(Element.ALIGN_MIDDLE);
            logoCell.setPaddingRight(8);
            header.addCell(logoCell);
        }

        PdfPCell bizCell = new PdfPCell();
        bizCell.setBorder(Rectangle.NO_BORDER);
        bizCell.setVerticalAlignment(Element.ALIGN_MIDDLE);
        bizCell.addElement(new Paragraph(bizName.toUpperCase(), fBizName));
        if (!bizAddress.isBlank()) {
            bizCell.addElement(new Paragraph(bizAddress, fSub));
        }
        if (!bizPhone.isBlank()) {
            bizCell.addElement(new Paragraph("Telp: " + bizPhone, fSub));
        }
        header.addCell(bizCell);

        PdfPCell metaCell = new PdfPCell();
        metaCell.setBorder(Rectangle.NO_BORDER);
        metaCell.setVerticalAlignment(Element.ALIGN_MIDDLE);
        Paragraph pTitle = new Paragraph("LAPORAN BISNIS & KEUANGAN", fReportTitle);
        pTitle.setAlignment(Element.ALIGN_RIGHT);
        Paragraph pPeriod = new Paragraph("Periode: " + periodText, fTdBold);
        pPeriod.setAlignment(Element.ALIGN_RIGHT);
        Paragraph pPrinted = new Paragraph("Dicetak: " + printedAt, fSub);
        pPrinted.setAlignment(Element.ALIGN_RIGHT);
        metaCell.addElement(pTitle);
        metaCell.addElement(pPeriod);
        metaCell.addElement(pPrinted);
        header.addCell(metaCell);
        doc.add(header);

        // Garis pemisah biru elegan
        PdfPTable divider = new PdfPTable(1);
        divider.setWidthPercentage(100);
        divider.setSpacingAfter(14);
        PdfPCell divCell = new PdfPCell();
        divCell.setBorder(Rectangle.BOTTOM);
        divCell.setBorderColorBottom(PDF_BLUE);
        divCell.setBorderWidthBottom(2f);
        divCell.setFixedHeight(2);
        divider.addCell(divCell);
        doc.add(divider);

        // 2. KARTU KPI RINGKASAN (4 Kolom)
        PdfPTable kpiGrid = new PdfPTable(4);
        kpiGrid.setWidthPercentage(100);
        kpiGrid.setSpacingAfter(16);
        addKpiCard(kpiGrid, "PENJUALAN BERSIH", rpFmt.apply(r.get("totalSales")), fKpiLabel, fKpiVal, PDF_BLUE_BG, PDF_BLUE);
        addKpiCard(kpiGrid, "LABA KOTOR", rpFmt.apply(r.get("grossProfit")), fKpiLabel, fKpiVal, PDF_ZEBRA, PDF_NAVY);
        addKpiCard(kpiGrid, "PENGELUARAN", rpFmt.apply(r.get("totalExpenses")), fKpiLabel, fKpiRed, PDF_ZEBRA, PDF_RED);
        addKpiCard(kpiGrid, "ESTIMASI LABA BERSIH", rpFmt.apply(r.get("netProfit")), fKpiLabel, fKpiGreen, PDF_GREEN_BG, PDF_GREEN);
        doc.add(kpiGrid);

        // 3. TABEL RINGKASAN LABA RUGI
        doc.add(sectionTitle("1. Ringkasan Laba Rugi", fH2));
        PdfPTable summary = new PdfPTable(new float[]{4f, 2f});
        summary.setWidthPercentage(100);
        summary.setSpacingBefore(4);
        summary.setSpacingAfter(14);
        addHeaderCell(summary, "Komponen Keuangan", fTh, Element.ALIGN_LEFT);
        addHeaderCell(summary, "Nominal", fTh, Element.ALIGN_RIGHT);
        addSummaryRow(summary, "Total Penjualan Bersih", rpFmt.apply(r.get("totalSales")), fTd, false, null);
        addSummaryRow(summary, "Harga Pokok Penjualan (HPP)", "(" + rpFmt.apply(r.get("totalCogs")) + ")", fTd, true, null);
        addSummaryRow(summary, "Laba Kotor (Penjualan - HPP)", rpFmt.apply(r.get("grossProfit")), fTdBold, false, PDF_BLUE_BG);
        addSummaryRow(summary, "Pemasukan Lainnya (Non-POS)", rpFmt.apply(r.get("totalManualIncome")), fTd, true, null);
        addSummaryRow(summary, "Total Pengeluaran Operasional", "(" + rpFmt.apply(r.get("totalExpenses")) + ")", fRedBold, false, null);
        addSummaryRow(summary, "Estimasi Laba Bersih", rpFmt.apply(r.get("netProfit")), fGreenBold, false, PDF_GREEN_BG);
        doc.add(summary);

        // 4. RINGKASAN METODE PEMBAYARAN (TERMASUK QRIS) & TRANSAKSI PER AKUN PENGGUNA
        List<Object[]> paymentSummary = (List<Object[]>) r.get("paymentSummary");
        List<Map<String, Object>> cashierStats = (List<Map<String, Object>>) r.get("cashierStats");
        List<Map<String, Object>> cashAccountStats = (List<Map<String, Object>>) r.get("cashAccountStats");
        long qrisCount = (Long) r.get("qrisCount");
        BigDecimal qrisTotal = (BigDecimal) r.get("qrisTotal");

        doc.add(sectionTitle("2. Metode Pembayaran (QRIS: " + qrisCount + " transaksi • " + rpFmt.apply(qrisTotal) + ") & Transaksi per Akun", fH2));
        PdfPTable split = new PdfPTable(new float[]{1f, 0.08f, 1.15f});
        split.setWidthPercentage(100);
        split.setSpacingBefore(4);
        split.setSpacingAfter(12);

        PdfPTable payTbl = new PdfPTable(new float[]{2.2f, 1f, 2.2f});
        payTbl.setWidthPercentage(100);
        addHeaderCell(payTbl, "Metode", fTh, Element.ALIGN_LEFT);
        addHeaderCell(payTbl, "Trx", fTh, Element.ALIGN_CENTER);
        addHeaderCell(payTbl, "Total", fTh, Element.ALIGN_RIGHT);
        int pi = 0;
        for (Object[] ps : paymentSummary) {
            boolean isQris = "QRIS".equalsIgnoreCase(String.valueOf(ps[0]));
            Color bg = isQris ? PDF_BLUE_BG : ((pi % 2 == 1) ? PDF_ZEBRA : Color.WHITE);
            pi++;
            addDataCell(payTbl, String.valueOf(ps[0]), fTdBold, Element.ALIGN_LEFT, bg);
            addDataCell(payTbl, String.valueOf(ps[1]), isQris ? fTdBold : fTd, Element.ALIGN_CENTER, bg);
            addDataCell(payTbl, rpFmt.apply(ps[2]), isQris ? fTdBold : fTd, Element.ALIGN_RIGHT, bg);
        }
        if (paymentSummary.isEmpty()) {
            addEmptyRow(payTbl, 3, "Belum ada pembayaran", fTdMuted);
        }

        PdfPTable cashTbl = new PdfPTable(new float[]{2.1f, 1.2f, 0.9f, 2.0f});
        cashTbl.setWidthPercentage(100);
        addHeaderCell(cashTbl, "Akun Pengguna", fTh, Element.ALIGN_LEFT);
        addHeaderCell(cashTbl, "Role", fTh, Element.ALIGN_CENTER);
        addHeaderCell(cashTbl, "Trx", fTh, Element.ALIGN_CENTER);
        addHeaderCell(cashTbl, "Total", fTh, Element.ALIGN_RIGHT);
        int ci = 0;
        for (Map<String, Object> cs : cashierStats) {
            Color bg = (ci++ % 2 == 1) ? PDF_ZEBRA : Color.WHITE;
            addDataCell(cashTbl, String.valueOf(cs.get("name")), fTdBold, Element.ALIGN_LEFT, bg);
            addDataCell(cashTbl, String.valueOf(cs.get("role")), fTdMuted, Element.ALIGN_CENTER, bg);
            addDataCell(cashTbl, String.valueOf(cs.get("count")), fTdBold, Element.ALIGN_CENTER, bg);
            addDataCell(cashTbl, rpFmt.apply(cs.get("total")), fTd, Element.ALIGN_RIGHT, bg);
        }
        if (cashierStats.isEmpty()) {
            addEmptyRow(cashTbl, 4, "Belum ada transaksi", fTdMuted);
        }

        PdfPCell leftWrap = new PdfPCell(payTbl);
        leftWrap.setBorder(Rectangle.NO_BORDER);
        leftWrap.setPadding(0);
        PdfPCell gap = new PdfPCell();
        gap.setBorder(Rectangle.NO_BORDER);
        PdfPCell rightWrap = new PdfPCell(cashTbl);
        rightWrap.setBorder(Rectangle.NO_BORDER);
        rightWrap.setPadding(0);
        split.addCell(leftWrap);
        split.addCell(gap);
        split.addCell(rightWrap);
        doc.add(split);

        if (!cashAccountStats.isEmpty()) {
            PdfPTable accTbl = new PdfPTable(new float[]{2.3f, 1.3f, 1.1f, 2f, 2f});
            accTbl.setWidthPercentage(100);
            accTbl.setSpacingAfter(14);
            addHeaderCell(accTbl, "Akun Kas / Rekening", fTh, Element.ALIGN_LEFT);
            addHeaderCell(accTbl, "Jenis", fTh, Element.ALIGN_CENTER);
            addHeaderCell(accTbl, "Jml Trx", fTh, Element.ALIGN_CENTER);
            addHeaderCell(accTbl, "Total Masuk", fTh, Element.ALIGN_RIGHT);
            addHeaderCell(accTbl, "Total Keluar", fTh, Element.ALIGN_RIGHT);
            int ai = 0;
            for (Map<String, Object> a : cashAccountStats) {
                Color bg = (ai++ % 2 == 1) ? PDF_ZEBRA : Color.WHITE;
                addDataCell(accTbl, String.valueOf(a.get("name")), fTdBold, Element.ALIGN_LEFT, bg);
                addDataCell(accTbl, String.valueOf(a.get("type")), fTdMuted, Element.ALIGN_CENTER, bg);
                addDataCell(accTbl, String.valueOf(a.get("count")), fTdBold, Element.ALIGN_CENTER, bg);
                addDataCell(accTbl, rpFmt.apply(a.get("totalIn")), fGreenBold, Element.ALIGN_RIGHT, bg);
                addDataCell(accTbl, rpFmt.apply(a.get("totalOut")), fRedBold, Element.ALIGN_RIGHT, bg);
            }
            doc.add(accTbl);
        }

        // 5. DAFTAR TRANSAKSI PENJUALAN
        doc.add(sectionTitle("3. Daftar Transaksi Penjualan", fH2));
        PdfPTable salesTable = new PdfPTable(new float[]{0.6f, 2.3f, 1.9f, 1.8f, 1.8f, 1.3f});
        salesTable.setWidthPercentage(100);
        salesTable.setHeaderRows(1);
        salesTable.setSpacingBefore(4);
        salesTable.setSpacingAfter(14);
        addHeaderCell(salesTable, "No", fTh, Element.ALIGN_CENTER);
        addHeaderCell(salesTable, "No. Invoice", fTh, Element.ALIGN_LEFT);
        addHeaderCell(salesTable, "Tanggal", fTh, Element.ALIGN_LEFT);
        addHeaderCell(salesTable, "Kasir", fTh, Element.ALIGN_LEFT);
        addHeaderCell(salesTable, "Total", fTh, Element.ALIGN_RIGHT);
        addHeaderCell(salesTable, "Status", fTh, Element.ALIGN_CENTER);

        List<Sale> sales = (List<Sale>) r.get("sales");
        int sNo = 1;
        for (Sale s : sales) {
            Color bg = (sNo % 2 == 0) ? PDF_ZEBRA : Color.WHITE;
            boolean ok = "COMPLETED".equals(s.getStatus());
            addDataCell(salesTable, String.valueOf(sNo++), fTdMuted, Element.ALIGN_CENTER, bg);
            addDataCell(salesTable, s.getInvoiceNumber(), fTdBold, Element.ALIGN_LEFT, bg);
            addDataCell(salesTable, s.getCreatedAt().format(dtf), fTd, Element.ALIGN_LEFT, bg);
            addDataCell(salesTable, s.getUser() != null ? s.getUser().getName() : "-", fTd, Element.ALIGN_LEFT, bg);
            addDataCell(salesTable, rpFmt.apply(s.getTotal()), fTdBold, Element.ALIGN_RIGHT, bg);
            addDataCell(salesTable, ok ? "SELESAI" : "BATAL", ok ? fGreenBold : fRedBold, Element.ALIGN_CENTER, bg);
        }
        if (sales.isEmpty()) {
            addEmptyRow(salesTable, 6, "Belum ada transaksi penjualan pada periode ini.", fTdMuted);
        } else {
            PdfPCell totLabel = new PdfPCell(new Phrase("TOTAL PENJUALAN SELESAI", fTdBold));
            totLabel.setColspan(4);
            totLabel.setBackgroundColor(PDF_BLUE_BG);
            totLabel.setBorderColor(PDF_BORDER);
            totLabel.setPadding(6);
            totLabel.setHorizontalAlignment(Element.ALIGN_RIGHT);
            salesTable.addCell(totLabel);

            PdfPCell totVal = new PdfPCell(new Phrase(rpFmt.apply(r.get("totalSales")), fTdBold));
            totVal.setColspan(2);
            totVal.setBackgroundColor(PDF_BLUE_BG);
            totVal.setBorderColor(PDF_BORDER);
            totVal.setPadding(6);
            totVal.setHorizontalAlignment(Element.ALIGN_RIGHT);
            salesTable.addCell(totVal);
        }
        doc.add(salesTable);

        // 6. DAFTAR PENGELUARAN
        List<Expense> expenses = (List<Expense>) r.get("expenses");
        if (!expenses.isEmpty()) {
            doc.add(sectionTitle("4. Daftar Pengeluaran Operasional", fH2));
            PdfPTable expTable = new PdfPTable(new float[]{0.6f, 1.5f, 1.8f, 3.3f, 1.8f});
            expTable.setWidthPercentage(100);
            expTable.setHeaderRows(1);
            expTable.setSpacingBefore(4);
            addHeaderCell(expTable, "No", fTh, Element.ALIGN_CENTER);
            addHeaderCell(expTable, "Tanggal", fTh, Element.ALIGN_LEFT);
            addHeaderCell(expTable, "Kategori", fTh, Element.ALIGN_LEFT);
            addHeaderCell(expTable, "Keterangan", fTh, Element.ALIGN_LEFT);
            addHeaderCell(expTable, "Nominal", fTh, Element.ALIGN_RIGHT);
            int eNo = 1;
            for (Expense e : expenses) {
                Color bg = (eNo % 2 == 0) ? PDF_ZEBRA : Color.WHITE;
                addDataCell(expTable, String.valueOf(eNo++), fTdMuted, Element.ALIGN_CENTER, bg);
                addDataCell(expTable, e.getExpenseDate().format(dateFmt), fTd, Element.ALIGN_LEFT, bg);
                addDataCell(expTable, e.getCategory() != null ? e.getCategory().getName() : "Umum", fTd, Element.ALIGN_LEFT, bg);
                addDataCell(expTable, e.getDescription(), fTd, Element.ALIGN_LEFT, bg);
                addDataCell(expTable, rpFmt.apply(e.getAmount()), fRedBold, Element.ALIGN_RIGHT, bg);
            }
            PdfPCell totExpLbl = new PdfPCell(new Phrase("TOTAL PENGELUARAN", fTdBold));
            totExpLbl.setColspan(4);
            totExpLbl.setBackgroundColor(PDF_ZEBRA);
            totExpLbl.setBorderColor(PDF_BORDER);
            totExpLbl.setPadding(6);
            totExpLbl.setHorizontalAlignment(Element.ALIGN_RIGHT);
            expTable.addCell(totExpLbl);

            PdfPCell totExpVal = new PdfPCell(new Phrase(rpFmt.apply(r.get("totalExpenses")), fRedBold));
            totExpVal.setBackgroundColor(PDF_ZEBRA);
            totExpVal.setBorderColor(PDF_BORDER);
            totExpVal.setPadding(6);
            totExpVal.setHorizontalAlignment(Element.ALIGN_RIGHT);
            expTable.addCell(totExpVal);
            doc.add(expTable);
        }

        doc.close();
        return baos.toByteArray();
    }

    private Image loadBusinessLogo(String logoUrl) {
        if (logoUrl == null || logoUrl.isBlank()) return null;
        try {
            if (logoUrl.startsWith("/uploads/")) {
                String filename = logoUrl.substring("/uploads/".length());
                if (filename.contains("..") || filename.contains("/") || filename.contains("\\")) return null;
                Path path = Paths.get(uploadDir).toAbsolutePath().normalize().resolve(filename);
                if (Files.exists(path) && Files.isRegularFile(path)) {
                    byte[] bytes = Files.readAllBytes(path);
                    return Image.getInstance(bytes);
                }
            }
        } catch (Exception ignored) {
            // Jika format gambar tidak didukung OpenPDF (mis. SVG/WEBP tertentu), lanjut tanpa logo
        }
        return null;
    }

    private Paragraph sectionTitle(String title, Font font) {
        Paragraph p = new Paragraph(title, font);
        p.setSpacingBefore(4);
        p.setSpacingAfter(4);
        return p;
    }

    private void addKpiCard(PdfPTable grid, String label, String value, Font fLabel, Font fVal, Color bg, Color accent) {
        PdfPCell cell = new PdfPCell();
        cell.setBackgroundColor(bg);
        cell.setBorderColor(PDF_BORDER);
        cell.setBorderColorTop(accent);
        cell.setBorderWidthTop(2.2f);
        cell.setPadding(8);
        Paragraph p1 = new Paragraph(label, fLabel);
        Paragraph p2 = new Paragraph(value, fVal);
        p2.setSpacingBefore(3);
        cell.addElement(p1);
        cell.addElement(p2);
        grid.addCell(cell);
    }

    private void addHeaderCell(PdfPTable table, String text, Font font, int align) {
        PdfPCell c = new PdfPCell(new Phrase(text, font));
        c.setBackgroundColor(PDF_BLUE);
        c.setBorderColor(PDF_BLUE);
        c.setHorizontalAlignment(align);
        c.setVerticalAlignment(Element.ALIGN_MIDDLE);
        c.setPadding(6.5f);
        table.addCell(c);
    }

    private void addDataCell(PdfPTable table, String text, Font font, int align, Color bg) {
        PdfPCell c = new PdfPCell(new Phrase(text != null ? text : "-", font));
        c.setBackgroundColor(bg);
        c.setBorderColor(PDF_BORDER);
        c.setHorizontalAlignment(align);
        c.setVerticalAlignment(Element.ALIGN_MIDDLE);
        c.setPadding(5.5f);
        table.addCell(c);
    }

    private void addEmptyRow(PdfPTable table, int colspan, String text, Font font) {
        PdfPCell c = new PdfPCell(new Phrase(text, font));
        c.setColspan(colspan);
        c.setBorderColor(PDF_BORDER);
        c.setHorizontalAlignment(Element.ALIGN_CENTER);
        c.setPadding(10);
        table.addCell(c);
    }

    private void addSummaryRow(PdfPTable table, String label, String val, Font font, boolean zebra, Color customBg) {
        Color bg = customBg != null ? customBg : (zebra ? PDF_ZEBRA : Color.WHITE);
        addDataCell(table, label, font, Element.ALIGN_LEFT, bg);
        addDataCell(table, val, font, Element.ALIGN_RIGHT, bg);
    }

    private static class FooterPageEvent extends PdfPageEventHelper {
        private final String bizName;
        private final String printedAt;
        private final Font footerFont = new Font(Font.HELVETICA, 7.5f, Font.NORMAL, PDF_MUTED);

        FooterPageEvent(String bizName, String printedAt) {
            this.bizName = bizName;
            this.printedAt = printedAt;
        }

        @Override
        public void onEndPage(PdfWriter writer, Document document) {
            PdfContentByte cb = writer.getDirectContent();
            float left = document.left();
            float right = document.right();
            float y = document.bottom() - 18;

            ColumnText.showTextAligned(cb, Element.ALIGN_LEFT,
                    new Phrase("CASHFLOW  •  " + bizName + "  •  Dicetak " + printedAt, footerFont),
                    left, y, 0);
            ColumnText.showTextAligned(cb, Element.ALIGN_RIGHT,
                    new Phrase("Halaman " + writer.getPageNumber(), footerFont),
                    right, y, 0);
        }
    }

    /* =====================================================================
       EKSPOR EXCEL RAPIH & TERFORMAT (TABEL PROFESIONAL)
       ===================================================================== */

    @Transactional(readOnly = true)
    @SuppressWarnings("unchecked")
    public byte[] exportExcel(Long businessId, LocalDate startDate, LocalDate endDate) {
        Map<String, Object> r = buildReport(businessId, startDate, endDate);
        String bizName = businessRepository.findById(businessId).map(Business::getName).orElse("CASHFLOW");
        DateTimeFormatter dateFmt = DateTimeFormatter.ofPattern("dd MMM yyyy", ID_LOCALE);
        DateTimeFormatter dtf = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
        String periodText = ((LocalDate) r.get("startDate")).format(dateFmt) + " s/d " + ((LocalDate) r.get("endDate")).format(dateFmt);

        String currencyCode = resolveCurrencyCode(businessId);
        String curSym = com.cashflow.util.CurrencyUtil.symbolOf(currencyCode);

        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            ExcelStyles st = new ExcelStyles(wb, curSym);

            // ---------------- Sheet 1: Laba Rugi ----------------
            XSSFSheet s1 = wb.createSheet("Laba Rugi");
            createBanner(s1, st, "LAPORAN LABA RUGI — " + bizName.toUpperCase(), "Periode: " + periodText, 2);

            Row h1 = s1.createRow(3);
            h1.setHeightInPoints(24);
            setCell(h1, 0, "Komponen Keuangan", st.headerLeft);
            setCell(h1, 1, "Nominal (" + currencyCode + ")", st.headerRight);

            Object[][] plRows = {
                    {"Total Penjualan Bersih", r.get("totalSales"), false, false},
                    {"Harga Pokok Penjualan (HPP)", r.get("totalCogs"), false, false},
                    {"Laba Kotor (Penjualan - HPP)", r.get("grossProfit"), true, false},
                    {"Pemasukan Lainnya (Non-POS)", r.get("totalManualIncome"), false, false},
                    {"Total Pengeluaran Operasional", r.get("totalExpenses"), false, false},
                    {"Estimasi Laba Bersih", r.get("netProfit"), false, true}
            };
            int rIdx = 4;
            for (int i = 0; i < plRows.length; i++) {
                Row row = s1.createRow(rIdx++);
                row.setHeightInPoints(21);
                boolean isSub = (Boolean) plRows[i][2];
                boolean isGrand = (Boolean) plRows[i][3];
                boolean zebra = (i % 2 == 1);

                CellStyle lblStyle = isGrand ? st.greenLabel : (isSub ? st.totalLabel : (zebra ? st.textZebra : st.text));
                CellStyle valStyle = isGrand ? st.greenCurrency : (isSub ? st.totalCurrency : (zebra ? st.currencyZebra : st.currency));
                setCell(row, 0, String.valueOf(plRows[i][0]), lblStyle);
                setCurrency(row, 1, (BigDecimal) plRows[i][1], valStyle);
            }
            s1.setColumnWidth(0, 38 * 256);
            s1.setColumnWidth(1, 24 * 256);
            s1.createFreezePane(0, 4);

            // ---------------- Sheet 2: Penjualan ----------------
            XSSFSheet s2 = wb.createSheet("Penjualan");
            createBanner(s2, st, "LAPORAN TRANSAKSI PENJUALAN — " + bizName.toUpperCase(), "Periode: " + periodText, 9);

            String[] salesCols = {"No", "No. Invoice", "Tanggal", "Kasir", "Subtotal", "Diskon", "Pajak", "Total", "Status"};
            Row h2 = s2.createRow(3);
            h2.setHeightInPoints(24);
            for (int i = 0; i < salesCols.length; i++) {
                CellStyle hs = (i >= 4 && i <= 7) ? st.headerRight : (i == 0 || i == 8 ? st.headerCenter : st.headerLeft);
                setCell(h2, i, salesCols[i], hs);
            }

            List<Sale> sales = (List<Sale>) r.get("sales");
            int idx2 = 4;
            BigDecimal sumSub = BigDecimal.ZERO, sumDisc = BigDecimal.ZERO, sumTax = BigDecimal.ZERO, sumTot = BigDecimal.ZERO;
            for (int i = 0; i < sales.size(); i++) {
                Sale s = sales.get(i);
                boolean zebra = (i % 2 == 1);
                Row row = s2.createRow(idx2++);
                row.setHeightInPoints(20);
                setInt(row, 0, i + 1, zebra ? st.centerZebra : st.center);
                setCell(row, 1, s.getInvoiceNumber(), zebra ? st.textZebra : st.text);
                setCell(row, 2, s.getCreatedAt().format(dtf), zebra ? st.textZebra : st.text);
                setCell(row, 3, s.getUser() != null ? s.getUser().getName() : "-", zebra ? st.textZebra : st.text);
                setCurrency(row, 4, s.getSubtotal(), zebra ? st.currencyZebra : st.currency);
                setCurrency(row, 5, s.getDiscount(), zebra ? st.currencyZebra : st.currency);
                setCurrency(row, 6, s.getTax(), zebra ? st.currencyZebra : st.currency);
                setCurrency(row, 7, s.getTotal(), zebra ? st.currencyZebra : st.currency);
                setCell(row, 8, "COMPLETED".equals(s.getStatus()) ? "SELESAI" : "BATAL", zebra ? st.centerZebra : st.center);
                if ("COMPLETED".equals(s.getStatus())) {
                    sumSub = sumSub.add(s.getSubtotal());
                    sumDisc = sumDisc.add(s.getDiscount());
                    sumTax = sumTax.add(s.getTax());
                    sumTot = sumTot.add(s.getTotal());
                }
            }
            Row tot2 = s2.createRow(idx2);
            tot2.setHeightInPoints(23);
            setCell(tot2, 0, "", st.totalLabel);
            setCell(tot2, 1, "TOTAL PENJUALAN SELESAI", st.totalLabel);
            setCell(tot2, 2, "", st.totalLabel);
            setCell(tot2, 3, "", st.totalLabel);
            setCurrency(tot2, 4, sumSub, st.totalCurrency);
            setCurrency(tot2, 5, sumDisc, st.totalCurrency);
            setCurrency(tot2, 6, sumTax, st.totalCurrency);
            setCurrency(tot2, 7, sumTot, st.totalCurrency);
            setCell(tot2, 8, "", st.totalLabel);
            s2.setAutoFilter(new CellRangeAddress(3, Math.max(3, idx2 - 1), 0, 8));
            s2.createFreezePane(0, 4);
            autoSizeColumns(s2, 9);

            // ---------------- Sheet 3: Pengeluaran ----------------
            XSSFSheet s3 = wb.createSheet("Pengeluaran");
            createBanner(s3, st, "LAPORAN PENGELUARAN — " + bizName.toUpperCase(), "Periode: " + periodText, 6);

            String[] expCols = {"No", "Tanggal", "Kategori", "Akun Kas", "Keterangan", "Nominal"};
            Row h3 = s3.createRow(3);
            h3.setHeightInPoints(24);
            for (int i = 0; i < expCols.length; i++) {
                CellStyle hs = (i == 5) ? st.headerRight : (i == 0 ? st.headerCenter : st.headerLeft);
                setCell(h3, i, expCols[i], hs);
            }
            List<Expense> expenses = (List<Expense>) r.get("expenses");
            int idx3 = 4;
            BigDecimal sumExp = BigDecimal.ZERO;
            for (int i = 0; i < expenses.size(); i++) {
                Expense e = expenses.get(i);
                boolean zebra = (i % 2 == 1);
                Row row = s3.createRow(idx3++);
                row.setHeightInPoints(20);
                setInt(row, 0, i + 1, zebra ? st.centerZebra : st.center);
                setCell(row, 1, e.getExpenseDate().format(dateFmt), zebra ? st.textZebra : st.text);
                setCell(row, 2, e.getCategory() != null ? e.getCategory().getName() : "Umum", zebra ? st.textZebra : st.text);
                setCell(row, 3, e.getCashAccount() != null ? e.getCashAccount().getName() : "-", zebra ? st.textZebra : st.text);
                setCell(row, 4, e.getDescription(), zebra ? st.textZebra : st.text);
                setCurrency(row, 5, e.getAmount(), zebra ? st.currencyZebra : st.currency);
                sumExp = sumExp.add(e.getAmount());
            }
            Row tot3 = s3.createRow(idx3);
            tot3.setHeightInPoints(23);
            setCell(tot3, 0, "", st.totalLabel);
            setCell(tot3, 1, "TOTAL PENGELUARAN", st.totalLabel);
            setCell(tot3, 2, "", st.totalLabel);
            setCell(tot3, 3, "", st.totalLabel);
            setCell(tot3, 4, "", st.totalLabel);
            setCurrency(tot3, 5, sumExp, st.totalCurrency);
            s3.setAutoFilter(new CellRangeAddress(3, Math.max(3, idx3 - 1), 0, 5));
            s3.createFreezePane(0, 4);
            autoSizeColumns(s3, 6);

            // ---------------- Sheet 4: Stok Produk ----------------
            XSSFSheet s4 = wb.createSheet("Stok Produk");
            createBanner(s4, st, "LAPORAN STOK PRODUK — " + bizName.toUpperCase(), "Per Tanggal: " + LocalDate.now(JAKARTA).format(dateFmt), 8);

            String[] pCols = {"No", "SKU", "Nama Produk", "Harga Modal", "Harga Jual", "Stok", "Minimum", "Nilai Stok"};
            Row h4 = s4.createRow(3);
            h4.setHeightInPoints(24);
            for (int i = 0; i < pCols.length; i++) {
                CellStyle hs = (i >= 3) ? st.headerRight : (i == 0 ? st.headerCenter : st.headerLeft);
                setCell(h4, i, pCols[i], hs);
            }
            List<Product> products = (List<Product>) r.get("products");
            int idx4 = 4;
            BigDecimal sumStockVal = BigDecimal.ZERO;
            for (int i = 0; i < products.size(); i++) {
                Product p = products.get(i);
                boolean zebra = (i % 2 == 1);
                BigDecimal val = p.getPurchasePrice().multiply(p.getStock());
                sumStockVal = sumStockVal.add(val);
                Row row = s4.createRow(idx4++);
                row.setHeightInPoints(20);
                setInt(row, 0, i + 1, zebra ? st.centerZebra : st.center);
                setCell(row, 1, p.getSku(), zebra ? st.textZebra : st.text);
                setCell(row, 2, p.getName(), zebra ? st.textZebra : st.text);
                setCurrency(row, 3, p.getPurchasePrice(), zebra ? st.currencyZebra : st.currency);
                setCurrency(row, 4, p.getSellingPrice(), zebra ? st.currencyZebra : st.currency);
                setNumber(row, 5, p.getStock(), zebra ? st.numberZebra : st.number);
                setNumber(row, 6, p.getMinimumStock(), zebra ? st.numberZebra : st.number);
                setCurrency(row, 7, val, zebra ? st.currencyZebra : st.currency);
            }
            Row tot4 = s4.createRow(idx4);
            tot4.setHeightInPoints(23);
            for (int c = 0; c < 7; c++) setCell(tot4, c, c == 1 ? "TOTAL NILAI PERSEDIAAN" : "", st.totalLabel);
            setCurrency(tot4, 7, sumStockVal, st.totalCurrency);
            s4.setAutoFilter(new CellRangeAddress(3, Math.max(3, idx4 - 1), 0, 7));
            s4.createFreezePane(0, 4);
            autoSizeColumns(s4, 8);

            // ---------------- Sheet 5: Pembayaran & Akun ----------------
            XSSFSheet s5 = wb.createSheet("Pembayaran & Akun");
            createBanner(s5, st, "RINGKASAN PEMBAYARAN QRIS & TRANSAKSI PER AKUN — " + bizName.toUpperCase(), "Periode: " + periodText, 5);

            int r5 = 3;
            Row hPay = s5.createRow(r5++);
            hPay.setHeightInPoints(24);
            setCell(hPay, 0, "Metode Pembayaran", st.headerLeft);
            setCell(hPay, 1, "Jumlah Transaksi", st.headerRight);
            setCell(hPay, 2, "Total Nominal", st.headerRight);
            List<Object[]> payList = (List<Object[]>) r.get("paymentSummary");
            for (int i = 0; i < payList.size(); i++) {
                Object[] ps = payList.get(i);
                boolean isQris = "QRIS".equalsIgnoreCase(String.valueOf(ps[0]));
                boolean zebra = (i % 2 == 1);
                Row row = s5.createRow(r5++);
                row.setHeightInPoints(20);
                setCell(row, 0, String.valueOf(ps[0]), isQris ? st.totalLabel : (zebra ? st.textZebra : st.text));
                setInt(row, 1, ps[1] instanceof Number n ? n.intValue() : 0, isQris ? st.totalLabel : (zebra ? st.numberZebra : st.number));
                setCurrency(row, 2, ps[2] instanceof BigDecimal b ? b : BigDecimal.ZERO, isQris ? st.totalCurrency : (zebra ? st.currencyZebra : st.currency));
            }
            Row qrisSummaryRow = s5.createRow(r5++);
            qrisSummaryRow.setHeightInPoints(22);
            setCell(qrisSummaryRow, 0, "RINGKASAN KHUSUS QRIS", st.greenLabel);
            setInt(qrisSummaryRow, 1, ((Long) r.get("qrisCount")).intValue(), st.greenLabel);
            setCurrency(qrisSummaryRow, 2, (BigDecimal) r.get("qrisTotal"), st.greenCurrency);

            r5++; // spasi
            Row hUsr = s5.createRow(r5++);
            hUsr.setHeightInPoints(24);
            setCell(hUsr, 0, "Nama Akun Pengguna", st.headerLeft);
            setCell(hUsr, 1, "Username", st.headerLeft);
            setCell(hUsr, 2, "Role", st.headerCenter);
            setCell(hUsr, 3, "Jumlah Transaksi", st.headerRight);
            setCell(hUsr, 4, "Total Penjualan", st.headerRight);
            List<Map<String, Object>> uStats = (List<Map<String, Object>>) r.get("cashierStats");
            for (int i = 0; i < uStats.size(); i++) {
                Map<String, Object> cs = uStats.get(i);
                boolean zebra = (i % 2 == 1);
                Row row = s5.createRow(r5++);
                row.setHeightInPoints(20);
                setCell(row, 0, String.valueOf(cs.get("name")), zebra ? st.textZebra : st.text);
                setCell(row, 1, String.valueOf(cs.get("username")), zebra ? st.textZebra : st.text);
                setCell(row, 2, String.valueOf(cs.get("role")), zebra ? st.centerZebra : st.center);
                setInt(row, 3, ((Long) cs.get("count")).intValue(), zebra ? st.numberZebra : st.number);
                setCurrency(row, 4, (BigDecimal) cs.get("total"), zebra ? st.currencyZebra : st.currency);
            }

            r5++; // spasi
            Row hAcc = s5.createRow(r5++);
            hAcc.setHeightInPoints(24);
            setCell(hAcc, 0, "Akun Kas / Rekening", st.headerLeft);
            setCell(hAcc, 1, "Jenis", st.headerCenter);
            setCell(hAcc, 2, "Jumlah Transaksi", st.headerRight);
            setCell(hAcc, 3, "Total Masuk", st.headerRight);
            setCell(hAcc, 4, "Total Keluar", st.headerRight);
            List<Map<String, Object>> aStats = (List<Map<String, Object>>) r.get("cashAccountStats");
            for (int i = 0; i < aStats.size(); i++) {
                Map<String, Object> a = aStats.get(i);
                boolean zebra = (i % 2 == 1);
                Row row = s5.createRow(r5++);
                row.setHeightInPoints(20);
                setCell(row, 0, String.valueOf(a.get("name")), zebra ? st.textZebra : st.text);
                setCell(row, 1, String.valueOf(a.get("type")), zebra ? st.centerZebra : st.center);
                setInt(row, 2, ((Long) a.get("count")).intValue(), zebra ? st.numberZebra : st.number);
                setCurrency(row, 3, (BigDecimal) a.get("totalIn"), zebra ? st.currencyZebra : st.currency);
                setCurrency(row, 4, (BigDecimal) a.get("totalOut"), zebra ? st.currencyZebra : st.currency);
            }
            s5.createFreezePane(0, 4);
            autoSizeColumns(s5, 5);

            wb.write(baos);
            return baos.toByteArray();
        } catch (Exception e) {
            throw new RuntimeException("Gagal membuat file Excel", e);
        }
    }

    private void createBanner(XSSFSheet sheet, ExcelStyles st, String title, String subtitle, int colCount) {
        Row r0 = sheet.createRow(0);
        r0.setHeightInPoints(26);
        Cell c0 = r0.createCell(0);
        c0.setCellValue(title);
        c0.setCellStyle(st.title);
        if (colCount > 1) sheet.addMergedRegion(new CellRangeAddress(0, 0, 0, colCount - 1));

        Row r1 = sheet.createRow(1);
        r1.setHeightInPoints(18);
        Cell c1 = r1.createCell(0);
        c1.setCellValue(subtitle);
        c1.setCellStyle(st.subtitle);
        if (colCount > 1) sheet.addMergedRegion(new CellRangeAddress(1, 1, 0, colCount - 1));
    }

    private void setCell(Row row, int col, String value, CellStyle style) {
        Cell cell = row.createCell(col);
        cell.setCellValue(value != null ? value : "-");
        cell.setCellStyle(style);
    }

    private void setInt(Row row, int col, int value, CellStyle style) {
        Cell cell = row.createCell(col);
        cell.setCellValue(value);
        cell.setCellStyle(style);
    }

    private void setNumber(Row row, int col, BigDecimal value, CellStyle style) {
        Cell cell = row.createCell(col);
        cell.setCellValue(value != null ? value.doubleValue() : 0.0);
        cell.setCellStyle(style);
    }

    private void setCurrency(Row row, int col, BigDecimal value, CellStyle style) {
        Cell cell = row.createCell(col);
        cell.setCellValue(value != null ? value.doubleValue() : 0.0);
        cell.setCellStyle(style);
    }

    private void autoSizeColumns(XSSFSheet sheet, int count) {
        for (int col = 0; col < count; col++) {
            int maxChars = 10;
            for (int r = 3; r <= sheet.getLastRowNum(); r++) {
                Row row = sheet.getRow(r);
                if (row == null) continue;
                Cell cell = row.getCell(col);
                if (cell == null) continue;
                int len = switch (cell.getCellType()) {
                    case STRING -> cell.getStringCellValue() != null ? cell.getStringCellValue().length() : 0;
                    case NUMERIC -> 16; // cukup untuk format "Rp 999.999.999"
                    default -> 8;
                };
                if (len > maxChars) maxChars = len;
            }
            int width = Math.min(maxChars + 5, 44) * 256;
            sheet.setColumnWidth(col, width);
        }
    }

    private static class ExcelStyles {
        final XSSFCellStyle title;
        final XSSFCellStyle subtitle;
        final XSSFCellStyle headerLeft;
        final XSSFCellStyle headerCenter;
        final XSSFCellStyle headerRight;
        final XSSFCellStyle text;
        final XSSFCellStyle textZebra;
        final XSSFCellStyle center;
        final XSSFCellStyle centerZebra;
        final XSSFCellStyle number;
        final XSSFCellStyle numberZebra;
        final XSSFCellStyle currency;
        final XSSFCellStyle currencyZebra;
        final XSSFCellStyle totalLabel;
        final XSSFCellStyle totalCurrency;
        final XSSFCellStyle greenLabel;
        final XSSFCellStyle greenCurrency;

        ExcelStyles(XSSFWorkbook wb, String currencySymbol) {
            DataFormat fmt = wb.createDataFormat();
            String safeSym = (currencySymbol != null && !currencySymbol.isBlank() ? currencySymbol : "Rp").replace("\"", "");
            short rpFmt = fmt.getFormat("\"" + safeSym + "\" #,##0");
            short numFmt = fmt.getFormat("#,##0");

            IndexedColorMap colorMap = wb.getStylesSource().getIndexedColors();
            XSSFColor cBlue = new XSSFColor(new byte[]{(byte) 37, (byte) 99, (byte) 235}, colorMap);
            XSSFColor cNavy = new XSSFColor(new byte[]{(byte) 30, (byte) 58, (byte) 138}, colorMap);
            XSSFColor cZebra = new XSSFColor(new byte[]{(byte) 248, (byte) 250, (byte) 252}, colorMap);
            XSSFColor cBlueBg = new XSSFColor(new byte[]{(byte) 239, (byte) 246, (byte) 255}, colorMap);
            XSSFColor cGreenBg = new XSSFColor(new byte[]{(byte) 220, (byte) 252, (byte) 231}, colorMap);
            XSSFColor cGreen = new XSSFColor(new byte[]{(byte) 21, (byte) 128, (byte) 61}, colorMap);
            XSSFColor cBorder = new XSSFColor(new byte[]{(byte) 203, (byte) 213, (byte) 225}, colorMap);
            XSSFColor cMuted = new XSSFColor(new byte[]{(byte) 100, (byte) 116, (byte) 139}, colorMap);

            XSSFFont fTitle = wb.createFont();
            fTitle.setFontName("Calibri");
            fTitle.setFontHeightInPoints((short) 14);
            fTitle.setBold(true);
            fTitle.setColor(cNavy);

            XSSFFont fSub = wb.createFont();
            fSub.setFontName("Calibri");
            fSub.setFontHeightInPoints((short) 10);
            fSub.setColor(cMuted);

            XSSFFont fHeader = wb.createFont();
            fHeader.setFontName("Calibri");
            fHeader.setFontHeightInPoints((short) 10);
            fHeader.setBold(true);
            fHeader.setColor(IndexedColors.WHITE.getIndex());

            XSSFFont fBody = wb.createFont();
            fBody.setFontName("Calibri");
            fBody.setFontHeightInPoints((short) 10);

            XSSFFont fBold = wb.createFont();
            fBold.setFontName("Calibri");
            fBold.setFontHeightInPoints((short) 10);
            fBold.setBold(true);

            XSSFFont fGreenBold = wb.createFont();
            fGreenBold.setFontName("Calibri");
            fGreenBold.setFontHeightInPoints((short) 10);
            fGreenBold.setBold(true);
            fGreenBold.setColor(cGreen);

            title = wb.createCellStyle();
            title.setFont(fTitle);
            title.setVerticalAlignment(VerticalAlignment.CENTER);

            subtitle = wb.createCellStyle();
            subtitle.setFont(fSub);
            subtitle.setVerticalAlignment(VerticalAlignment.CENTER);

            headerLeft = makeHeader(wb, fHeader, cBlue, HorizontalAlignment.LEFT);
            headerCenter = makeHeader(wb, fHeader, cBlue, HorizontalAlignment.CENTER);
            headerRight = makeHeader(wb, fHeader, cBlue, HorizontalAlignment.RIGHT);

            text = makeData(wb, fBody, null, cBorder, HorizontalAlignment.LEFT, (short) 0);
            textZebra = makeData(wb, fBody, cZebra, cBorder, HorizontalAlignment.LEFT, (short) 0);
            center = makeData(wb, fBody, null, cBorder, HorizontalAlignment.CENTER, (short) 0);
            centerZebra = makeData(wb, fBody, cZebra, cBorder, HorizontalAlignment.CENTER, (short) 0);
            number = makeData(wb, fBody, null, cBorder, HorizontalAlignment.RIGHT, numFmt);
            numberZebra = makeData(wb, fBody, cZebra, cBorder, HorizontalAlignment.RIGHT, numFmt);
            currency = makeData(wb, fBody, null, cBorder, HorizontalAlignment.RIGHT, rpFmt);
            currencyZebra = makeData(wb, fBody, cZebra, cBorder, HorizontalAlignment.RIGHT, rpFmt);

            totalLabel = makeData(wb, fBold, cBlueBg, cBorder, HorizontalAlignment.LEFT, (short) 0);
            totalLabel.setBorderTop(BorderStyle.MEDIUM);
            totalCurrency = makeData(wb, fBold, cBlueBg, cBorder, HorizontalAlignment.RIGHT, rpFmt);
            totalCurrency.setBorderTop(BorderStyle.MEDIUM);

            greenLabel = makeData(wb, fGreenBold, cGreenBg, cBorder, HorizontalAlignment.LEFT, (short) 0);
            greenLabel.setBorderTop(BorderStyle.MEDIUM);
            greenCurrency = makeData(wb, fGreenBold, cGreenBg, cBorder, HorizontalAlignment.RIGHT, rpFmt);
            greenCurrency.setBorderTop(BorderStyle.MEDIUM);
        }

        private XSSFCellStyle makeHeader(XSSFWorkbook wb, XSSFFont font, XSSFColor bg, HorizontalAlignment align) {
            XSSFCellStyle s = wb.createCellStyle();
            s.setFont(font);
            s.setFillForegroundColor(bg);
            s.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            s.setAlignment(align);
            s.setVerticalAlignment(VerticalAlignment.CENTER);
            s.setBorderTop(BorderStyle.THIN);
            s.setBorderBottom(BorderStyle.THIN);
            s.setBorderLeft(BorderStyle.THIN);
            s.setBorderRight(BorderStyle.THIN);
            return s;
        }

        private XSSFCellStyle makeData(XSSFWorkbook wb, XSSFFont font, XSSFColor bg, XSSFColor border,
                                       HorizontalAlignment align, short dataFmt) {
            XSSFCellStyle s = wb.createCellStyle();
            s.setFont(font);
            if (bg != null) {
                s.setFillForegroundColor(bg);
                s.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            }
            s.setAlignment(align);
            s.setVerticalAlignment(VerticalAlignment.CENTER);
            s.setBorderTop(BorderStyle.THIN);
            s.setBorderBottom(BorderStyle.THIN);
            s.setBorderLeft(BorderStyle.THIN);
            s.setBorderRight(BorderStyle.THIN);
            s.setTopBorderColor(border);
            s.setBottomBorderColor(border);
            s.setLeftBorderColor(border);
            s.setRightBorderColor(border);
            if (dataFmt != 0) s.setDataFormat(dataFmt);
            return s;
        }
    }
}
