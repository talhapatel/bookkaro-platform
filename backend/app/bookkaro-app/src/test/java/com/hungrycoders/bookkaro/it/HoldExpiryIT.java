package com.hungrycoders.bookkaro.it;

import com.hungrycoders.bookkaro.booking.service.BookingService;
import com.hungrycoders.bookkaro.common.cluster.ClusterLock;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class HoldExpiryIT extends IntegrationTest {

    @Autowired
    BookingService bookings;

    @Autowired
    JdbcClient db;

    @Autowired
    ClusterLock clusterLock;

    @Test
    void expiredHoldsReleaseSeatsAndCannotBePaid() throws Exception {
        var show = fixtures.newShow();
        String token = fixtures.customerToken();
        long bookingId = readLong(postAs(token, "/api/v1/bookings",
                "{\"showId\":%d,\"seatIds\":%s}".formatted(show.showId(), show.seats(0, 2))), "$.id");

        // "time travel": pretend 8 minutes passed (booking and its seats share the same expiry)
        db.sql("update booking.booking set hold_expires_at = now() - interval '1 minute' where id = :id")
                .param("id", bookingId).update();
        db.sql("update booking.show_seat set hold_expires_at = now() - interval '1 minute' where booking_id = :id")
                .param("id", bookingId).update();

        // even BEFORE the sweeper runs, the seat map already shows the seats as free again
        getAs(null, "/api/v1/shows/" + show.showId() + "/seat-map").andExpect(jsonPath("$.rows[0].seats[0].status").value("AVAILABLE"));
        postAs(token, "/api/v1/payments", "{\"bookingId\":%d,\"method\":\"UPI\",\"upiId\":\"success@bookkaro\"}".formatted(bookingId))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("HOLD_EXPIRED"));

        bookings.expireHolds(100);
        getAs(token, "/api/v1/bookings/" + bookingId).andExpect(jsonPath("$.status").value("EXPIRED"));
        assertThat(db.sql("select count(*) from booking.show_seat where booking_id = :id").param("id", bookingId)
                .query(Long.class).single()).isZero();
    }

    @Test
    void clusterLockLetsOnlyOneInstanceRunAJob() throws Exception {
        var insideJob = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        // "instance 1" takes the lock and keeps it for a moment
        CompletableFuture<Boolean> first = CompletableFuture.supplyAsync(() -> clusterLock.runExclusively("it.job", () -> {
            insideJob.countDown();
            try {
                release.await(5, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }));
        assertThat(insideJob.await(5, TimeUnit.SECONDS)).isTrue();

        // "instance 2" tries at the same time -> skipped
        assertThat(clusterLock.runExclusively("it.job", () -> { })).isFalse();

        release.countDown();
        assertThat(first.get(5, TimeUnit.SECONDS)).isTrue();
        // lock is released with the transaction -> next run works
        assertThat(clusterLock.runExclusively("it.job", () -> { })).isTrue();
    }
}
