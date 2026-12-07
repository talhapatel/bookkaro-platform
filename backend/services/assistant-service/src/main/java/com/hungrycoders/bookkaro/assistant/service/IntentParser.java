package com.hungrycoders.bookkaro.assistant.service;

import com.hungrycoders.bookkaro.assistant.dto.ChatIntent;
import com.hungrycoders.bookkaro.assistant.dto.ChatIntent.Type;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Understands a chat message with plain rules - no AI, answers in microseconds.
 *
 * <p>Why have this next to an LLM? Small local models (1.5B-3B) on a laptop CPU are slow and unreliable at
 * multi-step tool calling. Most movie-booking messages are simple ("comedy shows tomorrow in Pune",
 * "book 2 seats for RRR"), so rules handle them instantly and the LLM is only asked when the rules give up.
 * Pure Java, no Spring - see IntentParserTest.
 */
public class IntentParser {

    private static final List<String> LANGUAGES = List.of("Hindi", "English", "Tamil", "Telugu", "Marathi", "Kannada",
            "Malayalam", "Bengali");
    private static final Map<String, String> GENRES = Map.ofEntries(
            Map.entry("comedy", "Comedy"), Map.entry("funny", "Comedy"), Map.entry("action", "Action"),
            Map.entry("drama", "Drama"), Map.entry("thriller", "Thriller"), Map.entry("horror", "Horror"),
            Map.entry("scary", "Horror"), Map.entry("romance", "Romance"), Map.entry("romantic", "Romance"),
            Map.entry("animation", "Animation"), Map.entry("animated", "Animation"), Map.entry("cartoon", "Animation"),
            Map.entry("sci-fi", "Sci-Fi"), Map.entry("scifi", "Sci-Fi"), Map.entry("science fiction", "Sci-Fi"),
            Map.entry("family", "Family"), Map.entry("kids", "Family"), Map.entry("mystery", "Mystery"),
            Map.entry("fantasy", "Fantasy"), Map.entry("adventure", "Adventure"));
    private static final Map<String, Integer> NUMBERS = Map.of("one", 1, "two", 2, "three", 3, "four", 4, "five", 5,
            "six", 6, "seven", 7, "eight", 8, "nine", 9, "ten", 10);
    private static final Map<String, Integer> ORDINALS = Map.of("first", 1, "1st", 1, "second", 2, "2nd", 2,
            "third", 3, "3rd", 3, "fourth", 4, "4th", 4, "fifth", 5, "5th", 5);
    private static final Set<String> TITLE_STOP_WORDS = Set.of("the", "chapter", "conclusion", "last", "and", "of");
    private static final List<String> POLICY_WORDS = List.of("refund", "policy", "convenience fee", "coupon", "offer",
            "discount", "payment failed", "money deducted", "deducted", "how long", "hold", "id proof", "entry",
            "print", "outside food", "food", "popcorn", "account", "support", "contact", "cancellation", "cancels",
            "cancelled", "allowed", "charge", "gst", "tax", "rules");

    private static final Pattern SEATS = Pattern.compile(
            "\\b(\\d{1,2}|one|two|three|four|five|six|seven|eight|nine|ten)\\s*(?:seats?|tickets?|people|persons?|of us|adults?)\\b");
    private static final Pattern FOR_N = Pattern.compile("\\bfor\\s+(\\d{1,2}|one|two|three|four|five|six)\\b(?!\\s*(?:pm|am|:))");
    private static final Pattern CLOCK = Pattern.compile("\\b(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm)\\b|\\b(\\d{1,2}):(\\d{2})\\b");
    private static final Pattern BARE_NUMBER = Pattern.compile("^\\s*(?:#|no\\.?|number|option)?\\s*(\\d{1,2})\\s*$");
    private static final Pattern BOOKING_REF = Pattern.compile("\\b(BK[A-Z0-9]{6,12})\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern ISO_DATE = Pattern.compile("\\b(\\d{4}-\\d{2}-\\d{2})\\b");

    private final List<String> movieTitles;
    private final List<String> cities;

    public IntentParser(List<String> movieTitles, List<String> cities) {
        this.movieTitles = movieTitles;
        this.cities = cities;
    }

    public ChatIntent parse(String message, LocalDate today) {
        String text = " " + message.toLowerCase(Locale.ROOT).replaceAll("[?!.,]", " ").replaceAll("\\s+", " ") + " ";
        String movie = findMovie(text);
        String genre = GENRES.entrySet().stream().filter(e -> text.contains(" " + e.getKey() + " ")
                || text.contains(" " + e.getKey() + "s ")).map(Map.Entry::getValue).findFirst().orElse(null);
        String language = LANGUAGES.stream().filter(l -> text.contains(" " + l.toLowerCase(Locale.ROOT))).findFirst().orElse(null);
        String city = cities.stream().filter(c -> text.contains(" " + c.toLowerCase(Locale.ROOT))).findFirst().orElse(null);
        LocalDate date = findDate(text, today);
        LocalTime[] time = findTime(text);
        Integer seats = findSeats(text);
        String category = Set.of("classic", "prime", "recliner").stream().filter(c -> text.contains(" " + c))
                .map(c -> c.toUpperCase(Locale.ROOT)).findFirst().orElse(null);
        Integer pick = findPick(text);
        Matcher ref = BOOKING_REF.matcher(message);
        String bookingRef = ref.find() ? ref.group(1).toUpperCase(Locale.ROOT) : null;

        Type type = findType(text, movie, genre, language, date, time[0] != null, bookingRef);
        if (type == Type.UNKNOWN && (pick != null || seats != null || BARE_NUMBER.matcher(message).matches())) {
            type = Type.ANSWER;
            if (pick == null && seats == null) pick = Integer.valueOf(BARE_NUMBER.matcher(message).replaceAll("$1").trim());
        }
        return new ChatIntent(type, movie, genre, language, city, date, time[0], time[1], seats, category, pick, bookingRef);
    }

    private Type findType(String t, String movie, String genre, String language, LocalDate date, boolean hasTime,
                          String bookingRef) {
        if (t.contains(" cancel ") && (t.contains("booking") || t.contains("ticket") || bookingRef != null
                || t.contains(" my "))) return Type.CANCEL;
        if (t.contains("my booking") || t.contains("my ticket") || t.contains("my order") || t.contains("bookings ")) {
            return Type.MY_BOOKINGS;
        }
        if (containsAny(t, " book ", " booking for ", " reserve ", " buy ", " get tickets", " get me ", " hold ")
                && !containsAny(t, "how many", "how long", "can i book")) return Type.BOOK;
        if (POLICY_WORDS.stream().anyMatch(t::contains) && movie == null) return Type.POLICY;
        if (movie != null || genre != null || language != null || date != null || hasTime
                || containsAny(t, " show", " movie", " film", " watch", " playing", " cinema", " timing")) {
            return Type.FIND_SHOWS;
        }
        if (containsAny(t, " hi ", " hello ", " hey ", " namaste ", " thanks ", " thank you ")) return Type.GREETING;
        return Type.UNKNOWN;
    }

    private String findMovie(String text) {
        String plain = normalise(text);
        for (String title : movieTitles) {
            if (plain.contains(" " + normalise(title).trim() + " ")) return title;
        }
        for (String title : movieTitles) { // "kgf", "baahubali": the first meaningful word of the title
            for (String word : normalise(title).trim().split(" ")) {
                if (word.length() >= 3 && !TITLE_STOP_WORDS.contains(word) && !word.chars().allMatch(Character::isDigit)) {
                    if (plain.contains(" " + word + " ") || ("baahubali".equals(word) && plain.contains(" bahubali "))) return title;
                    break;
                }
            }
        }
        return null;
    }

    /** "tomorrow", "saturday", "2026-12-08" -> a date (null when not understood). Used for the LLM's answer too. */
    public static LocalDate parseDateWord(String word, LocalDate today) {
        return findDate(" " + word.toLowerCase(Locale.ROOT).trim() + " ", today);
    }

    private static LocalDate findDate(String t, LocalDate today) {
        if (t.contains("day after tomorrow")) return today.plusDays(2);
        if (t.contains("tomorrow")) return today.plusDays(1);
        if (containsAny(t, " today", "tonight")) return today;
        for (DayOfWeek day : DayOfWeek.values()) {
            String name = day.name().toLowerCase(Locale.ROOT);
            if (t.contains(" " + name) || t.contains(" " + name.substring(0, 3) + " ")) {
                return today.with(TemporalAdjusters.nextOrSame(day));
            }
        }
        Matcher iso = ISO_DATE.matcher(t);
        return iso.find() ? LocalDate.parse(iso.group(1)) : null;
    }

    /** [from, to] - both null when no time was mentioned. */
    private static LocalTime[] findTime(String t) {
        Matcher m = CLOCK.matcher(t);
        if (m.find()) {
            int hour;
            int minute;
            if (m.group(1) != null) {
                hour = Integer.parseInt(m.group(1)) % 12 + ("pm".equals(m.group(3)) ? 12 : 0);
                minute = m.group(2) == null ? 0 : Integer.parseInt(m.group(2));
            } else {
                hour = Integer.parseInt(m.group(4));
                minute = Integer.parseInt(m.group(5));
            }
            if (hour < 24 && minute < 60) {
                LocalTime at = LocalTime.of(hour, minute);
                return new LocalTime[]{at.minusMinutes(45), at.plusMinutes(45)};
            }
        }
        if (t.contains("morning")) return new LocalTime[]{LocalTime.of(6, 0), LocalTime.of(12, 0)};
        if (t.contains("afternoon")) return new LocalTime[]{LocalTime.of(12, 0), LocalTime.of(17, 0)};
        if (t.contains("evening")) return new LocalTime[]{LocalTime.of(17, 0), LocalTime.of(21, 30)};
        if (containsAny(t, "tonight", " night")) return new LocalTime[]{LocalTime.of(18, 0), LocalTime.of(23, 59)};
        return new LocalTime[]{null, null};
    }

    private static Integer findSeats(String t) {
        for (Pattern p : List.of(SEATS, FOR_N)) {
            Matcher m = p.matcher(t);
            if (m.find()) {
                String n = m.group(1);
                int value = NUMBERS.getOrDefault(n, n.chars().allMatch(Character::isDigit) ? Integer.parseInt(n) : 0);
                if (value >= 1 && value <= 10) return value;
            }
        }
        return null;
    }

    private static Integer findPick(String t) {
        for (var e : ORDINALS.entrySet()) {
            if (t.contains(" " + e.getKey() + " ")) return e.getValue();
        }
        Matcher m = Pattern.compile("(?:#|option |number |no\\.? )(\\d{1,2})\\b").matcher(t);
        return m.find() ? Integer.parseInt(m.group(1)) : null;
    }

    private static String normalise(String s) {
        return " " + s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9 ]", "").replaceAll("\\s+", " ") + " ";
    }

    private static boolean containsAny(String text, String... words) {
        for (String w : words) if (text.contains(w)) return true;
        return false;
    }
}
