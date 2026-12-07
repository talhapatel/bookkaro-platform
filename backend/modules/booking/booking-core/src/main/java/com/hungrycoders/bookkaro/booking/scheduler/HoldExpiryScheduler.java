package com.hungrycoders.bookkaro.booking.scheduler;

import com.hungrycoders.bookkaro.booking.service.BookingService;
import com.hungrycoders.bookkaro.common.cluster.ClusterLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Periodically releases expired holds. Seats whose hold ran out are ALREADY treated as available
 * by the claim query, so this job is housekeeping (status + events), not a correctness requirement.
 *
 * <p>With several app instances, {@link ClusterLock} makes sure only one of them runs it at a time.
 */
@Component
class HoldExpiryScheduler {

    private final BookingService bookings;
    private final ClusterLock clusterLock;

    HoldExpiryScheduler(BookingService bookings, ClusterLock clusterLock) {
        this.bookings = bookings;
        this.clusterLock = clusterLock;
    }

    @Scheduled(fixedDelayString = "${bookkaro.booking.expiry-check-ms:15000}")
    void releaseExpiredHolds() {
        clusterLock.runExclusively("booking.hold-expiry", () -> bookings.expireHolds(100));
    }
}
