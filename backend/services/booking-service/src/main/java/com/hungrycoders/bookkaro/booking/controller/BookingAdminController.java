package com.hungrycoders.bookkaro.booking.controller;

import com.hungrycoders.bookkaro.booking.service.BookingQueryService;
import com.hungrycoders.bookkaro.booking.dto.BookingViews.BookingStats;
import com.hungrycoders.bookkaro.booking.dto.BookingViews.BookingView;
import com.hungrycoders.bookkaro.booking.entity.BookingStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/admin/bookings")
class BookingAdminController {

    private final BookingQueryService queries;

    BookingAdminController(BookingQueryService queries) {
        this.queries = queries;
    }

    @GetMapping("/stats")
    BookingStats stats() {
        return queries.stats();
    }

    @GetMapping
    List<BookingView> byStatus(@RequestParam(defaultValue = "CONFIRMED") BookingStatus status) {
        return queries.byStatus(status);
    }
}
