package com.hungrycoders.bookkaro.booking.demo;

import com.hungrycoders.bookkaro.booking.entity.Coupon;
import com.hungrycoders.bookkaro.booking.service.OfferService;
import com.hungrycoders.bookkaro.common.cluster.ClusterLock;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;

/** Demo coupons (FIRST50, WEEKEND20, FLAT100). Shows and seats arrive by themselves from catalog-service's events. */
@Component
@ConditionalOnProperty(name = "bookkaro.demo.enabled", havingValue = "true")
class DemoOffersSeeder implements ApplicationRunner {

    private final OfferService offers;
    private final Clock clock;
    private final ClusterLock clusterLock;

    DemoOffersSeeder(OfferService offers, Clock clock, ClusterLock clusterLock) {
        this.offers = offers;
        this.clock = clock;
        this.clusterLock = clusterLock;
    }

    @Override
    public void run(ApplicationArguments args) {
        clusterLock.runExclusively("demo-offers-seeder", () -> {
            LocalDate until = LocalDate.now(clock).plusYears(1);
            offers.createIfMissing("FIRST50", "50% off your tickets, up to Rs 150", Coupon.Type.PERCENTAGE,
                    new BigDecimal("50"), new BigDecimal("150"), new BigDecimal("200"), until);
            offers.createIfMissing("WEEKEND20", "20% off, up to Rs 200 on orders above Rs 300", Coupon.Type.PERCENTAGE,
                    new BigDecimal("20"), new BigDecimal("200"), new BigDecimal("300"), until);
            offers.createIfMissing("FLAT100", "Flat Rs 100 off on tickets worth Rs 500+", Coupon.Type.FLAT,
                    new BigDecimal("100"), null, new BigDecimal("500"), until);
        });
    }
}
