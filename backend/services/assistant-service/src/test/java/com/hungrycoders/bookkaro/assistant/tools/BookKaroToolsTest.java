package com.hungrycoders.bookkaro.assistant.tools;

import com.hungrycoders.bookkaro.assistant.service.ActionService;
import com.hungrycoders.bookkaro.assistant.entity.PendingAction;
import com.hungrycoders.bookkaro.assistant.repository.PendingActionStore;
import com.hungrycoders.bookkaro.contracts.booking.BookingCommands;
import com.hungrycoders.bookkaro.contracts.booking.BookingCommands.HeldBooking;
import com.hungrycoders.bookkaro.contracts.booking.BookingQueries;
import com.hungrycoders.bookkaro.contracts.catalog.CatalogQueries;
import com.hungrycoders.bookkaro.contracts.catalog.CatalogQueries.ShowSnapshot;
import com.hungrycoders.bookkaro.common.error.BookKaroException;
import com.hungrycoders.bookkaro.common.error.ErrorCode;
import org.junit.jupiter.api.Test;
import org.springframework.ai.support.ToolCallbacks;
import org.springframework.ai.tool.ToolCallback;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Tests the tools exactly the way the LLM uses them: Spring AI turns each @Tool method into a
 * ToolCallback with a JSON schema, and the model "calls" it with a JSON string of arguments.
 */
class BookKaroToolsTest {

    private final Clock clock = Clock.fixed(Instant.parse("2026-12-07T09:00:00Z"), ZoneOffset.UTC); // a Monday
    private final CatalogQueries catalog = mock(CatalogQueries.class);
    private final BookingQueries bookingQueries = mock(BookingQueries.class);
    private final BookingCommands bookingCommands = mock(BookingCommands.class);
    private final PendingActionStore actions = mock(PendingActionStore.class);
    private final ToolsFactory factory = new ToolsFactory(catalog, bookingQueries, bookingCommands, actions,
            mock(ActionService.class), clock);
    private final ToolFindings findings = new ToolFindings();
    private final ToolCallback[] chatTools = ToolCallbacks.from(factory.forChat(42L, "42:conv-1", findings));

    @Test
    void exposesReadAndPrepareToolsWithSchemas() {
        assertThat(Arrays.stream(chatTools).map(c -> c.getToolDefinition().name()))
                .containsExactlyInAnyOrder("searchMovies", "findShowtimes", "checkSeatAvailability", "myBookings",
                        "holdSeats", "requestCancellation");
        assertThat(tool(chatTools, "holdSeats").getToolDefinition().inputSchema()).contains("showId").contains("seats");
    }

    @Test
    void findShowtimesResolvesTomorrowAndRecordsShowsForTheUi() {
        var show = new ShowSnapshot(5, 1, "RRR", "UA", "Telugu", "2D", 3, "Cineverse", "Hyderabad", "Audi 1",
                LocalDateTime.of(2026, 12, 8, 20, 30), LocalDateTime.of(2026, 12, 8, 23, 35), "SCHEDULED");
        when(catalog.findShows(eq("Hyderabad"), isNull(), eq(LocalDate.of(2026, 12, 8)))).thenReturn(List.of(show));

        String json = tool(chatTools, "findShowtimes").call("{\"city\":\"Hyderabad\",\"date\":\"tomorrow\"}");

        assertThat(json).contains("RRR").contains("Tue 8 Dec, 8:30 PM");
        assertThat(findings.shows()).extracting(BookKaroTools.ShowOption::showId).containsExactly(5L);
    }

    @Test
    void weekdaysMeanTheNextSuchDay() {
        var tools = factory.forChat(42L, "k", new ToolFindings());
        assertThat(tools.parseDate("saturday")).isEqualTo(LocalDate.of(2026, 12, 12));
        assertThat(tools.parseDate("Monday")).isEqualTo(LocalDate.of(2026, 12, 7));
        assertThat(tools.parseDate("someday")).isNull();
    }

    @Test
    void holdSeatsHoldsAndCreatesAConfirmCardButNeverPays() {
        var held = new HeldBooking(77, "BK-77", "RRR", "Cineverse", LocalDateTime.of(2026, 12, 8, 20, 30),
                List.of("F7", "F8"), "PRIME", new BigDecimal("620.00"), clock.instant().plusSeconds(480));
        when(bookingCommands.holdBestSeats(42L, 5L, 2, null)).thenReturn(held);
        when(actions.latestPending("42:conv-1")).thenReturn(Optional.empty());
        var action = new PendingAction(UUID.randomUUID(), 42, "42:conv-1", PendingAction.Type.PAY_BOOKING, 77,
                "summary", PendingAction.Status.PENDING, null, held.holdExpiresAt(), clock.instant());
        when(actions.create(eq(42L), eq("42:conv-1"), eq(PendingAction.Type.PAY_BOOKING), eq(77L), anyString(), any()))
                .thenReturn(action);

        String json = tool(chatTools, "holdSeats").call("{\"showId\":5,\"seats\":2}");

        assertThat(json).contains(action.id().toString()).contains("F7, F8").contains("Confirm & pay");
        assertThat(findings.actions()).containsExactly(action);
    }

    @Test
    void businessErrorsAreReturnedToTheModelAsText() {
        when(actions.latestPending(anyString())).thenReturn(Optional.empty());
        when(bookingCommands.holdBestSeats(anyLong(), anyLong(), anyInt(), any()))
                .thenThrow(new BookKaroException(ErrorCode.SEATS_UNAVAILABLE, "No 9 seats together"));

        String json = tool(chatTools, "holdSeats").call("{\"showId\":5,\"seats\":9}");

        assertThat(json).contains("No 9 seats together");
        assertThat(findings.actions()).isEmpty();
    }

    @Test
    void anonymousCallersCannotHoldSeatsOrSeeBookings() {
        var anonymous = ToolCallbacks.from(factory.forMcp(null));

        assertThat(tool(anonymous, "holdSeats").call("{\"showId\":5,\"seats\":2}")).contains("not signed in");
        assertThat(tool(anonymous, "myBookings").call("{}")).contains("not signed in");
        verifyNoInteractions(bookingCommands, bookingQueries);
    }

    private static ToolCallback tool(ToolCallback[] callbacks, String name) {
        return Arrays.stream(callbacks).filter(c -> c.getToolDefinition().name().equals(name)).findFirst().orElseThrow();
    }
}
