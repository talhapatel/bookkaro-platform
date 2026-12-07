package com.hungrycoders.bookkaro.booking.rules.pricing;

import com.hungrycoders.bookkaro.booking.entity.Coupon;
import com.hungrycoders.bookkaro.booking.entity.ShowSeat;
import com.hungrycoders.bookkaro.contracts.catalog.SeatCategory;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pricing is pure business logic: fast unit tests, no database. A tiny Spring context is used only so
 * the rules are discovered and ordered exactly like in production (@Order on each PricingRule).
 */
class PricingEngineTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-07T10:00:00Z"), ZoneOffset.UTC);

    @Configuration
    @ComponentScan("com.hungrycoders.bookkaro.booking.rules.pricing")
    static class Rules {
        @Bean
        Clock clock() {
            return CLOCK;
        }
    }

    private final PricingEngine engine = new AnnotationConfigApplicationContext(Rules.class).getBean(PricingEngine.class);

    private static ShowSeat seat(String price) {
        return new ShowSeat(1, 1, "A", 1, 1, SeatCategory.CLASSIC, new BigDecimal(price));
    }

    private static Coupon percent(String code, int pct, int cap, int min) {
        return new Coupon(code, "test", Coupon.Type.PERCENTAGE, BigDecimal.valueOf(pct), BigDecimal.valueOf(cap),
                BigDecimal.valueOf(min), LocalDate.of(2027, 1, 1));
    }

    @Test
    void addsConvenienceFeeAndGstPerTicket() {
        PriceBreakdown bill = engine.price(List.of(seat("200"), seat("300")), null, null);

        assertThat(bill.subtotal()).isEqualByComparingTo("500");
        assertThat(bill.convenienceFee()).isEqualByComparingTo("60");   // 2 x 30
        assertThat(bill.tax()).isEqualByComparingTo("10.80");           // 18% of 60
        assertThat(bill.total()).isEqualByComparingTo("570.80");
    }

    @Test
    void percentageCouponIsCapped() {
        PriceBreakdown bill = engine.price(List.of(seat("400"), seat("400")), percent("FIRST50", 50, 150, 200), "first50");

        assertThat(bill.discount()).isEqualByComparingTo("150");        // 50% of 800 = 400, capped at 150
        assertThat(bill.appliedCoupon()).isEqualTo("FIRST50");
        assertThat(bill.total()).isEqualByComparingTo("720.80");          // 800 + 60 fee + 10.80 GST - 150
    }

    @Test
    void flatCouponNeedsMinimumOrder() {
        var flat = new Coupon("FLAT100", "test", Coupon.Type.FLAT, BigDecimal.valueOf(100), null,
                BigDecimal.valueOf(500), LocalDate.of(2027, 1, 1));

        PriceBreakdown tooSmall = engine.price(List.of(seat("250")), flat, "FLAT100");
        assertThat(tooSmall.discount()).isEqualByComparingTo("0");
        assertThat(tooSmall.couponMessage()).contains("500");

        PriceBreakdown ok = engine.price(List.of(seat("250"), seat("250")), flat, "FLAT100");
        assertThat(ok.discount()).isEqualByComparingTo("100");
    }

    @Test
    void unknownCouponIsReportedNotApplied() {
        PriceBreakdown bill = engine.price(List.of(seat("250")), null, "NOPE");

        assertThat(bill.discount()).isEqualByComparingTo("0");
        assertThat(bill.appliedCoupon()).isNull();
        assertThat(bill.couponMessage()).contains("invalid");
    }
}
