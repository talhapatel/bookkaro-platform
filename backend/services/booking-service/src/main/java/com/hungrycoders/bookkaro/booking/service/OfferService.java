package com.hungrycoders.bookkaro.booking.service;

import com.hungrycoders.bookkaro.booking.dto.BookingViews;
import com.hungrycoders.bookkaro.booking.dto.BookingViews.OfferView;
import com.hungrycoders.bookkaro.booking.entity.Coupon;
import com.hungrycoders.bookkaro.booking.repository.CouponRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;

@Service
public class OfferService {

    private final CouponRepository coupons;
    private final Clock clock;

    OfferService(CouponRepository coupons, Clock clock) {
        this.coupons = coupons;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<OfferView> activeOffers() {
        return coupons.findByActiveTrueAndValidUntilGreaterThanEqualOrderByCode(LocalDate.now(clock)).stream()
                .map(OfferView::from).toList();
    }

    @Transactional
    public void createIfMissing(String code, String description, Coupon.Type type, BigDecimal value,
                                BigDecimal maxDiscount, BigDecimal minOrder, LocalDate validUntil) {
        if (!coupons.existsById(code)) {
            coupons.save(new Coupon(code, description, type, value, maxDiscount, minOrder, validUntil));
        }
    }
}
