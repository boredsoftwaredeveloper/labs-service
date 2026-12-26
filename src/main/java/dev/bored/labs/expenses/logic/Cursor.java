package dev.bored.labs.expenses.logic;

import dev.bored.common.exception.InvalidRequestException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.List;
import java.util.function.Function;
import java.util.function.ToLongFunction;

/**
 * Keyset paging: lists are newest first and a page carries an opaque cursor that names the last item it holds. The
 * people and the groups are ordered by the internal id (cursor {@code v1}); the expenses and the payments of a group by
 * date, then by the time they were created, then by id (cursor {@code v2}). The ids of a sequence are only ascending
 * inside one instance, so the time of creation, not the id, says which of two items of the same date is newer. The
 * activity of all groups mixes expenses and payments: the same order, and a payment before an expense when both were
 * created at the same moment (cursor {@code v3}). The cursor only moves the position inside the caller's own rows;
 * every query still filters by owner, so a forged cursor reaches nothing else. A cursor of another kind is refused like
 * any other text that is not ours.
 */
public final class Cursor {

    public static final int DEFAULT_LIMIT = 50;
    public static final int MAX_LIMIT = 200;

    /** The position before the newest item: the first page. */
    public static final long FIRST_PAGE = Long.MAX_VALUE;

    /** The position before the newest item of a list ordered by date: the first page. */
    public static final Dated FIRST_DATED_PAGE = new Dated(Dates.LATEST.toEpochDay() + 1, 1, Long.MAX_VALUE);

    /** The position before the newest item of the activity: the first page. */
    public static final Feed FIRST_FEED_PAGE = new Feed(FIRST_DATED_PAGE, Feed.PAYMENT);

    private static final int MAX_LENGTH = 200;
    private static final String VERSION = "v1:";
    private static final String DATED = "v2:";
    private static final String FEED = "v3:";
    private static final String INVALID = "That page cursor isn't valid.";

    /** The latest time of creation a cursor may name: far beyond any real one, and well inside what the database holds. */
    private static final long MAX_MICROS = LocalDate.of(2200, 1, 1).toEpochDay() * 86_400_000_000L;

    private Cursor() {
    }

    /**
     * One page of a list.
     *
     * @param items      the items, newest first
     * @param nextBefore the cursor of the next page, or null on the last page
     */
    public record Page<T>(List<T> items, String nextBefore) {
    }

    /**
     * The position of an item in a list ordered by date, time of creation and id, newest first.
     *
     * @param epochDay      the date of the item, as days since 1970-01-01
     * @param createdMicros the time the item was created, as microseconds since 1970-01-01
     * @param id            the internal id of the item
     */
    public record Dated(long epochDay, long createdMicros, long id) {

        public LocalDate day() {
            return LocalDate.ofEpochDay(epochDay);
        }

        public Instant created() {
            return Instant.EPOCH.plus(createdMicros, ChronoUnit.MICROS);
        }
    }

    /**
     * The position of an item in the activity, newest first. Of two items created at the same moment the payment is
     * newer than the expense.
     *
     * @param at   the date, time of creation and id of the item
     * @param kind {@link #EXPENSE} or {@link #PAYMENT}: the ids of the two kinds are not comparable
     */
    public record Feed(Dated at, int kind) {

        public static final int EXPENSE = 0;
        public static final int PAYMENT = 1;

        /**
         * The id below which an item of this kind, created at the very moment of this position, still comes before it:
         * the lower ids of its own kind, all of an older kind and none of a newer one.
         */
        public long idBound(int itemKind) {
            if (itemKind == kind) {
                return at.id();
            }
            return itemKind < kind ? Long.MAX_VALUE : 0;
        }
    }

    /** The page size asked for, capped into 1 to 200; 50 when the caller did not say. Never rejected. */
    public static int pageSize(Integer requested) {
        if (requested == null) {
            return DEFAULT_LIMIT;
        }
        return Math.max(1, Math.min(MAX_LIMIT, requested));
    }

    /** The cursor that names the item with this id. */
    public static String encode(long id) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString((VERSION + id).getBytes(StandardCharsets.UTF_8));
    }

    /** The cursor that names the item with this date, time of creation and id. */
    public static String encode(LocalDate day, Instant created, long id) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(
                (DATED + day.toEpochDay() + ":" + micros(created) + ":" + id).getBytes(StandardCharsets.UTF_8));
    }

    /** The cursor that names the item of the activity with this date, time of creation, kind and id. */
    public static String encode(LocalDate day, Instant created, int kind, long id) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(
                (FEED + day.toEpochDay() + ":" + micros(created) + ":" + kind + ":" + id).getBytes(StandardCharsets.UTF_8));
    }

    /** The time as whole microseconds, which is what the database keeps. */
    private static long micros(Instant time) {
        return ChronoUnit.MICROS.between(Instant.EPOCH, time);
    }

    /**
     * The id a cursor names.
     *
     * @param cursor the {@code before} parameter, or null for the first page
     * @return the id to page before, or {@link #FIRST_PAGE}
     * @throws InvalidRequestException when the cursor cannot be decoded
     */
    public static long decode(String cursor) {
        if (cursor == null) {
            return FIRST_PAGE;
        }
        return number(parts(cursor, VERSION, 1)[0]);
    }

    /**
     * The date, time of creation and id a cursor names.
     *
     * @param cursor the {@code before} parameter, or null for the first page
     * @return the position to page before, or {@link #FIRST_DATED_PAGE}
     * @throws InvalidRequestException when the cursor cannot be decoded, or names a date or time outside the accepted window
     */
    public static Dated decodeDated(String cursor) {
        if (cursor == null) {
            return FIRST_DATED_PAGE;
        }
        String[] parts = parts(cursor, DATED, 3);
        return dated(parts[0], parts[1], parts[2]);
    }

    /**
     * The date, time of creation, kind and id a cursor of the activity names.
     *
     * @param cursor the {@code before} parameter, or null for the first page
     * @return the position to page before, or {@link #FIRST_FEED_PAGE}
     * @throws InvalidRequestException when the cursor cannot be decoded, or names a date or time outside the accepted window
     */
    public static Feed decodeFeed(String cursor) {
        if (cursor == null) {
            return FIRST_FEED_PAGE;
        }
        String[] parts = parts(cursor, FEED, 4);
        int kind = switch (parts[2]) {
            case "0" -> Feed.EXPENSE;
            case "1" -> Feed.PAYMENT;
            default -> throw new InvalidRequestException(INVALID);
        };
        return new Feed(dated(parts[0], parts[1], parts[3]), kind);
    }

    private static Dated dated(String day, String created, String id) {
        long epochDay = number(day);
        long createdMicros = number(created);
        if (epochDay < Dates.EARLIEST.toEpochDay() || epochDay > Dates.LATEST.toEpochDay() || createdMicros > MAX_MICROS) {
            throw new InvalidRequestException(INVALID);
        }
        return new Dated(epochDay, createdMicros, number(id));
    }

    /** The colon-separated parts of a cursor of this kind: base64url, short, and with the kind in front. */
    private static String[] parts(String cursor, String kind, int count) {
        if (cursor.length() > MAX_LENGTH) {
            throw new InvalidRequestException(INVALID);
        }
        String text;
        try {
            text = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException notBase64) {
            throw new InvalidRequestException(INVALID);
        }
        String[] parts = text.startsWith(kind) ? text.substring(kind.length()).split(":", -1) : new String[0];
        if (parts.length != count) {
            throw new InvalidRequestException(INVALID);
        }
        return parts;
    }

    /** A positive whole number written in digits only, as the cursor writes it. */
    private static long number(String digits) {
        try {
            long number = Long.parseLong(digits);
            if (number > 0 && Long.toString(number).equals(digits)) {
                return number;
            }
        } catch (NumberFormatException notANumber) {
            // refused below, like every other cursor that is not ours
        }
        throw new InvalidRequestException(INVALID);
    }

    /**
     * Cuts a query result that asked for one row more than the page size into a page.
     *
     * @param rows the rows read, newest first, at most {@code size + 1}
     * @param size the page size
     * @param id   the internal id of a row
     * @param map  turns a row into an item
     */
    public static <R, T> Page<T> page(List<R> rows, int size, ToLongFunction<R> id, Function<R, T> map) {
        return pageBy(rows, size, row -> encode(id.applyAsLong(row)), map);
    }

    /**
     * Cuts a query result that asked for one row more than the page size into a page.
     *
     * @param rows   the rows read, newest first, at most {@code size + 1}
     * @param size   the page size
     * @param cursor the cursor that names a row
     * @param map    turns a row into an item
     */
    public static <R, T> Page<T> pageBy(List<R> rows, int size, Function<R, String> cursor, Function<R, T> map) {
        boolean more = rows.size() > size;
        List<R> shown = more ? rows.subList(0, size) : rows;
        String next = more ? cursor.apply(shown.get(size - 1)) : null;
        return new Page<>(shown.stream().map(map).toList(), next);
    }
}
