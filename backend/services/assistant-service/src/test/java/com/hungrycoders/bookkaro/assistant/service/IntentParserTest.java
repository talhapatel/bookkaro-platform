package com.hungrycoders.bookkaro.assistant.service;

import com.hungrycoders.bookkaro.assistant.dto.ChatIntent;
import com.hungrycoders.bookkaro.assistant.dto.ChatIntent.Type;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** The rule-based parser on the exact messages people typed into the chat. */
class IntentParserTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 12, 7);
    private final IntentParser parser = new IntentParser(
            List.of("3 Idiots", "Baahubali 2: The Conclusion", "Dangal", "K.G.F: Chapter 2", "RRR", "Stree", "Coco"),
            List.of("Mumbai", "Pune", "Delhi"));

    private ChatIntent parse(String text) {
        return parser.parse(text, MONDAY);
    }

    @Test
    void findsShowsFromEverydayQuestions() {
        assertThat(parse("What can I watch tonight?")).satisfies(i -> {
            assertThat(i.type()).isEqualTo(Type.FIND_SHOWS);
            assertThat(i.date()).isEqualTo(MONDAY);
            assertThat(i.timeFrom()).isEqualTo(LocalTime.of(18, 0));
        });
        assertThat(parse("i want to show something comedy")).satisfies(i -> {
            assertThat(i.type()).isEqualTo(Type.FIND_SHOWS);
            assertThat(i.genre()).isEqualTo("Comedy");
        });
        assertThat(parse("tomorrow pune any show")).satisfies(i -> {
            assertThat(i.type()).isEqualTo(Type.FIND_SHOWS);
            assertThat(i.city()).isEqualTo("Pune");
            assertThat(i.date()).isEqualTo(MONDAY.plusDays(1));
        });
    }

    @Test
    void understandsBookingRequests() {
        ChatIntent i = parse("Book 2 seats for RRR tomorrow evening in Mumbai");
        assertThat(i.type()).isEqualTo(Type.BOOK);
        assertThat(i.movie()).isEqualTo("RRR");
        assertThat(i.seats()).isEqualTo(2);
        assertThat(i.city()).isEqualTo("Mumbai");
        assertThat(i.timeFrom()).isEqualTo(LocalTime.of(17, 0));

        assertThat(parse("can you book something comedy for me?").type()).isEqualTo(Type.BOOK);
        assertThat(parse("book kgf for 3 at 8:30 pm")).satisfies(b -> {
            assertThat(b.movie()).isEqualTo("K.G.F: Chapter 2");
            assertThat(b.seats()).isEqualTo(3);
            assertThat(b.timeFrom()).isEqualTo(LocalTime.of(19, 45));
        });
        assertThat(parse("book the second one").pick()).isEqualTo(2);
        assertThat(parse("baahubali on saturday").date()).isEqualTo(LocalDate.of(2026, 12, 12));
    }

    @Test
    void shortAnswersToOurQuestions() {
        assertThat(parse("2")).satisfies(i -> {
            assertThat(i.type()).isEqualTo(Type.ANSWER);
            assertThat(i.pick()).isEqualTo(2);
        });
        assertThat(parse("3 tickets").seats()).isEqualTo(3);
        assertThat(parse("the first one").type()).isEqualTo(Type.ANSWER);
    }

    @Test
    void policyBookingsAndCancellations() {
        assertThat(parse("How much refund if I cancel 5 hours before?").type()).isEqualTo(Type.POLICY);
        assertThat(parse("what if the cinema cancels the show").type()).isEqualTo(Type.POLICY);
        assertThat(parse("show my bookings").type()).isEqualTo(Type.MY_BOOKINGS);
        assertThat(parse("cancel my latest booking").type()).isEqualTo(Type.CANCEL);
        assertThat(parse("Cancel BKX2PCSLT4 please").bookingRef()).isEqualTo("BKX2PCSLT4");
        assertThat(parse("hello").type()).isEqualTo(Type.GREETING);
    }
}
