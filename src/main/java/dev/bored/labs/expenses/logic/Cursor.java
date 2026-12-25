package dev.bored.labs.expenses.logic;

import dev.bored.common.exception.InvalidRequestException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.function.Function;
import java.util.function.ToLongFunction;

/**
 * Keyset paging: lists are newest first, ordered by the internal id, and a page carries an opaque cursor that names the
 * last item it holds. The cursor only moves the position inside the caller's own rows; every query still filters by
 * owner, so a forged cursor reaches nothing else.
 */
public final class Cursor {

    public static final int DEFAULT_LIMIT = 50;
    public static final int MAX_LIMIT = 200;

    /** The position before the newest item: the first page. */
    public static final long FIRST_PAGE = Long.MAX_VALUE;

    private static final int MAX_LENGTH = 200;
    private static final String VERSION = "v1:";
    private static final String INVALID = "That page cursor isn't valid.";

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
        if (cursor.length() > MAX_LENGTH) {
            throw new InvalidRequestException(INVALID);
        }
        String text;
        try {
            text = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException notBase64) {
            throw new InvalidRequestException(INVALID);
        }
        String digits = text.startsWith(VERSION) ? text.substring(VERSION.length()) : "";
        try {
            long id = Long.parseLong(digits);
            if (id > 0 && Long.toString(id).equals(digits)) {
                return id;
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
        boolean more = rows.size() > size;
        List<R> shown = more ? rows.subList(0, size) : rows;
        String next = more ? encode(id.applyAsLong(shown.get(size - 1))) : null;
        return new Page<>(shown.stream().map(map).toList(), next);
    }
}
