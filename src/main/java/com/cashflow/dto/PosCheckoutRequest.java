package com.cashflow.dto;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

public class PosCheckoutRequest {

    private Long customerId;
    private BigDecimal discount = BigDecimal.ZERO;
    private String paymentMethod = "CASH";
    private Long cashAccountId;
    private BigDecimal paidAmount = BigDecimal.ZERO;
    private String referenceNumber;
    private List<Item> items = new ArrayList<>();

    public static class Item {
        private Long productId;
        private BigDecimal quantity;

        public Long getProductId() { return productId; }
        public void setProductId(Long productId) { this.productId = productId; }
        public BigDecimal getQuantity() { return quantity; }
        public void setQuantity(BigDecimal quantity) { this.quantity = quantity; }
    }

    public Long getCustomerId() { return customerId; }
    public void setCustomerId(Long customerId) { this.customerId = customerId; }
    public BigDecimal getDiscount() { return discount; }
    public void setDiscount(BigDecimal discount) { this.discount = discount; }
    public String getPaymentMethod() { return paymentMethod; }
    public void setPaymentMethod(String paymentMethod) { this.paymentMethod = paymentMethod; }
    public Long getCashAccountId() { return cashAccountId; }
    public void setCashAccountId(Long cashAccountId) { this.cashAccountId = cashAccountId; }
    public BigDecimal getPaidAmount() { return paidAmount; }
    public void setPaidAmount(BigDecimal paidAmount) { this.paidAmount = paidAmount; }
    public String getReferenceNumber() { return referenceNumber; }
    public void setReferenceNumber(String referenceNumber) { this.referenceNumber = referenceNumber; }
    public List<Item> getItems() { return items; }
    public void setItems(List<Item> items) { this.items = items; }
}
