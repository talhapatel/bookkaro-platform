package com.hungrycoders.bookkaro.booking.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.LocalDate;

/** An offer like "FIRST50 - 50% off up to Rs 150". */
@Entity
@Table(name = "coupon", schema = "booking")
public class Coupon {

    public enum Type { PERCENTAGE, FLAT }

    @Id
    @Column(length = 20)
    private String code;

    @Column(nullable = false, length = 200)
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 12)
    private Type type;

    /** Percentage (e.g. 20) or flat rupees (e.g. 100). */
    @Column(name = "discount_value", nullable = false, precision = 10, scale = 2)
    private BigDecimal value;

    @Column(name = "max_discount", precision = 10, scale = 2)
    private BigDecimal maxDiscount;

    @Column(name = "min_order_amount", nullable = false, precision = 10, scale = 2)
    private BigDecimal minOrderAmount;

    @Column(name = "valid_until", nullable = false)
    private LocalDate validUntil;

    @Column(nullable = false)
    private boolean active;

    protected Coupon() {
    }

    public Coupon(String code, String description, Type type, BigDecimal value, BigDecimal maxDiscount,
                  BigDecimal minOrderAmount, LocalDate validUntil) {
        this.code = code.toUpperCase();
        this.description = description;
        this.type = type;
        this.value = value;
        this.maxDiscount = maxDiscount;
        this.minOrderAmount = minOrderAmount;
        this.validUntil = validUntil;
        this.active = true;
    }

    public boolean isUsableOn(LocalDate day) {
        return active && !day.isAfter(validUntil);
    }

    public String getCode() { return code; }
    public String getDescription() { return description; }
    public Type getType() { return type; }
    public BigDecimal getValue() { return value; }
    public BigDecimal getMaxDiscount() { return maxDiscount; }
    public BigDecimal getMinOrderAmount() { return minOrderAmount; }
    public LocalDate getValidUntil() { return validUntil; }
}
