package com.cashflow.service;

import com.cashflow.entity.*;
import com.cashflow.repository.*;
import com.lowagie.text.*;
import com.lowagie.text.Font;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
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

    private final SaleRepository saleRepository;
    private final SaleItemRepository saleItemRepository;
    private final PaymentRepository paymentRepository;
    private final ExpenseRepository expenseRepository;
    private final IncomeTransactionRepository incomeRepository;
    private final ProductRepository productRepository;
    private final BusinessRepository businessRepository;

    public ReportService(SaleRepository saleRepository,
                         SaleItemRepository saleItemRepository,
                         PaymentRepository paymentRepository,
                         ExpenseRepository expenseRepository,
                         IncomeTransactionRepository incomeRepository,
                         ProductRepository productRepository,
                         BusinessRepository businessRepository) {
        this.saleRepository = saleRepository;
        this.saleItemRepository = saleItemRepository;
        this.paymentRepository = paymentRepository;
        this.expenseRepository = expenseRepository;
        this.incomeRepository = incomeRepository;
        this.productRepository = productRepository;
        this.businessRepository = businessRepository;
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

        // Ringkasan aktivitas per kasir
        Map<String, Map<String, Object>> cashierStats = new LinkedHashMap<>();
        for (Sale s : sales) {
            if (!"COMPLETED".equals(s.getStatus())) continue;
            String name = s.getUser() != null ? s.getUser().getName() : "Unknown";
            Map<String, Object> st = cashierStats.computeIfAbsent(name, k -> {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("name", k);
                m.put("count", 0L);
                m.put("total", BigDecimal.ZERO);
                return m;
            });
            st.put("count", (Long) st.get("count") + 1);
            st.put("total", ((BigDecimal) st.get("total")).add(s.getTotal()));
        }

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("startDate", start);
        data.put("endDate", end);
        data.put("sales", sales);
        data.put("incomes", incomes);
        data.put("expenses", expenses);
        data.put("products", products);
        data.put("paymentSummary", paymentSummary);
        data.put("cashierStats", new ArrayList<>(cashierStats.values()));
        data.put("totalSales", totalSales);
        data.put("totalCogs", totalCogs);
        data.put("totalManualIncome", totalManualIncome);
        data.put("totalExpenses", totalExpenses);
        data.put("grossProfit", grossProfit);
        data.put("netProfit", netProfit);
        return data;
    }

    @Transactional(readOnly = true)
    @SuppressWarnings("unchecked")
    public byte[] exportPdf(Long businessId, LocalDate startDate, LocalDate endDate) {
        Map<String, Object> r = buildReport(businessId, startDate, endDate);
        String bizName = businessRepository.findById(businessId).map(Business::getName).orElse("CASHFLOW");
        NumberFormat rp = NumberFormat.getCurrencyInstance(new Locale("id", "ID"));
        rp.setMaximumFractionDigits(0);

        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        Document doc = new Document(PageSize.A4, 36, 36, 36, 36);
        PdfWriter.getInstance(doc, baos);
        doc.open();

        Font titleFont = new Font(Font.HELVETICA, 16, Font.BOLD, new Color(37, 99, 235));
        Font subFont = new Font(Font.HELVETICA, 10, Font.NORMAL, Color.DARK_GRAY);
        Font h2Font = new Font(Font.HELVETICA, 12, Font.BOLD, new Color(30, 41, 59));
        Font thFont = new Font(Font.HELVETICA, 9, Font.BOLD, Color.WHITE);
        Font tdFont = new Font(Font.HELVETICA, 9, Font.NORMAL, Color.BLACK);

        doc.add(new Paragraph("LAPORAN BISNIS & KEUANGAN - " + bizName.toUpperCase(), titleFont));
        doc.add(new Paragraph("Periode: " + r.get("startDate") + " s/d " + r.get("endDate"), subFont));
        doc.add(Chunk.NEWLINE);

        // Ringkasan Laba Rugi
        doc.add(new Paragraph("Ringkasan Laba Rugi", h2Font));
        PdfPTable summary = new PdfPTable(2);
        summary.setWidthPercentage(100);
        summary.setSpacingBefore(6);
        summary.setSpacingAfter(14);
        addSummaryRow(summary, "Total Penjualan Bersih", rp.format(r.get("totalSales")), tdFont);
        addSummaryRow(summary, "Harga Pokok Penjualan (HPP)", rp.format(r.get("totalCogs")), tdFont);
        addSummaryRow(summary, "Laba Kotor", rp.format(r.get("grossProfit")), tdFont);
        addSummaryRow(summary, "Pemasukan Lainnya", rp.format(r.get("totalManualIncome")), tdFont);
        addSummaryRow(summary, "Total Pengeluaran Operasional", rp.format(r.get("totalExpenses")), tdFont);
        addSummaryRow(summary, "Estimasi Laba Bersih", rp.format(r.get("netProfit")), new Font(Font.HELVETICA, 10, Font.BOLD, new Color(22, 163, 74)));
        doc.add(summary);

        // Daftar Penjualan
        doc.add(new Paragraph("Daftar Transaksi Penjualan", h2Font));
        PdfPTable salesTable = new PdfPTable(new float[]{2.2f, 2f, 2f, 1.8f, 1.4f});
        salesTable.setWidthPercentage(100);
        salesTable.setSpacingBefore(6);
        for (String h : List.of("Invoice", "Tanggal", "Kasir", "Total", "Status")) {
            PdfPCell c = new PdfPCell(new Phrase(h, thFont));
            c.setBackgroundColor(new Color(37, 99, 235));
            c.setPadding(6);
            salesTable.addCell(c);
        }
        DateTimeFormatter dtf = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
        for (Sale s : (List<Sale>) r.get("sales")) {
            salesTable.addCell(new Phrase(s.getInvoiceNumber(), tdFont));
            salesTable.addCell(new Phrase(s.getCreatedAt().format(dtf), tdFont));
            salesTable.addCell(new Phrase(s.getUser() != null ? s.getUser().getName() : "-", tdFont));
            salesTable.addCell(new Phrase(rp.format(s.getTotal()), tdFont));
            salesTable.addCell(new Phrase(s.getStatus(), tdFont));
        }
        doc.add(salesTable);
        doc.close();
        return baos.toByteArray();
    }

    private void addSummaryRow(PdfPTable table, String label, String val, Font font) {
        PdfPCell c1 = new PdfPCell(new Phrase(label, font));
        c1.setPadding(6);
        PdfPCell c2 = new PdfPCell(new Phrase(val, font));
        c2.setHorizontalAlignment(Element.ALIGN_RIGHT);
        c2.setPadding(6);
        table.addCell(c1);
        table.addCell(c2);
    }

    @Transactional(readOnly = true)
    @SuppressWarnings("unchecked")
    public byte[] exportExcel(Long businessId, LocalDate startDate, LocalDate endDate) {
        Map<String, Object> r = buildReport(businessId, startDate, endDate);
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            // Sheet 1: Laba Rugi
            Sheet s1 = wb.createSheet("Laba Rugi");
            Object[][] rows = {
                    {"Periode", r.get("startDate") + " s/d " + r.get("endDate")},
                    {"Total Penjualan", ((BigDecimal) r.get("totalSales")).doubleValue()},
                    {"Harga Pokok Penjualan (HPP)", ((BigDecimal) r.get("totalCogs")).doubleValue()},
                    {"Laba Kotor", ((BigDecimal) r.get("grossProfit")).doubleValue()},
                    {"Pemasukan Lainnya", ((BigDecimal) r.get("totalManualIncome")).doubleValue()},
                    {"Total Pengeluaran", ((BigDecimal) r.get("totalExpenses")).doubleValue()},
                    {"Estimasi Laba Bersih", ((BigDecimal) r.get("netProfit")).doubleValue()}
            };
            for (int i = 0; i < rows.length; i++) {
                Row row = s1.createRow(i);
                row.createCell(0).setCellValue(String.valueOf(rows[i][0]));
                if (rows[i][1] instanceof Double d) row.createCell(1).setCellValue(d);
                else row.createCell(1).setCellValue(String.valueOf(rows[i][1]));
            }

            // Sheet 2: Penjualan
            Sheet s2 = wb.createSheet("Penjualan");
            Row h2 = s2.createRow(0);
            String[] cols = {"Invoice", "Tanggal", "Kasir", "Subtotal", "Diskon", "Pajak", "Total", "Status"};
            for (int i = 0; i < cols.length; i++) h2.createCell(i).setCellValue(cols[i]);
            int idx = 1;
            for (Sale s : (List<Sale>) r.get("sales")) {
                Row row = s2.createRow(idx++);
                row.createCell(0).setCellValue(s.getInvoiceNumber());
                row.createCell(1).setCellValue(s.getCreatedAt().toString());
                row.createCell(2).setCellValue(s.getUser() != null ? s.getUser().getName() : "-");
                row.createCell(3).setCellValue(s.getSubtotal().doubleValue());
                row.createCell(4).setCellValue(s.getDiscount().doubleValue());
                row.createCell(5).setCellValue(s.getTax().doubleValue());
                row.createCell(6).setCellValue(s.getTotal().doubleValue());
                row.createCell(7).setCellValue(s.getStatus());
            }

            // Sheet 3: Stok Produk
            Sheet s3 = wb.createSheet("Stok Produk");
            Row h3 = s3.createRow(0);
            String[] pCols = {"SKU", "Nama Produk", "Harga Modal", "Harga Jual", "Stok", "Minimum", "Satuan"};
            for (int i = 0; i < pCols.length; i++) h3.createCell(i).setCellValue(pCols[i]);
            int pIdx = 1;
            for (Product p : (List<Product>) r.get("products")) {
                Row row = s3.createRow(pIdx++);
                row.createCell(0).setCellValue(p.getSku());
                row.createCell(1).setCellValue(p.getName());
                row.createCell(2).setCellValue(p.getPurchasePrice().doubleValue());
                row.createCell(3).setCellValue(p.getSellingPrice().doubleValue());
                row.createCell(4).setCellValue(p.getStock().doubleValue());
                row.createCell(5).setCellValue(p.getMinimumStock().doubleValue());
                row.createCell(6).setCellValue(p.getUnit());
            }

            wb.write(baos);
            return baos.toByteArray();
        } catch (Exception e) {
            throw new RuntimeException("Gagal membuat file Excel", e);
        }
    }
}
