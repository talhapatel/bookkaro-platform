package com.hungrycoders.bookkaro.booking.repository;

import com.hungrycoders.bookkaro.booking.entity.Coupon;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;

public interface CouponRepository extends JpaRepository<Coupon, String> {

    List<Coupon> findByActiveTrueAndValidUntilGreaterThanEqualOrderByCode(LocalDate today);
}
