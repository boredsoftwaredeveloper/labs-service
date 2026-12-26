package dev.bored.labs.support;

import java.util.Arrays;
import java.util.UUID;
import java.util.stream.Collectors;

/** Request bodies of the expense endpoints, written the way a client would send them. */
public final class Bodies {

    private Bodies() {
    }

    /** One participant: {@code value} is the amount, basis points or share count, or null for an equal split. */
    public static String split(UUID person, Long value) {
        return "{\"personId\":\"" + person + "\",\"value\":" + value + "}";
    }

    /** The participants of an equal split. */
    public static String[] equally(UUID... people) {
        return Arrays.stream(people).map(person -> split(person, null)).toArray(String[]::new);
    }

    public static String expense(String description, long amountMinor, UUID paidBy, String splitType, String date,
                                 String... splits) {
        return "{\"description\":\"" + description + "\",\"amountMinor\":" + amountMinor + ",\"paidByPersonId\":\""
                + paidBy + "\",\"splitType\":\"" + splitType + "\",\"date\":\"" + date + "\",\"splits\":["
                + String.join(",", splits) + "]}";
    }

    /** The same expense with the {@code version} that was read, as an update sends it. */
    public static String expenseUpdate(long version, String description, long amountMinor, UUID paidBy, String splitType,
                                       String date, String... splits) {
        String body = expense(description, amountMinor, paidBy, splitType, date, splits);
        return body.substring(0, body.length() - 1) + ",\"version\":" + version + "}";
    }

    public static String settlement(UUID from, UUID to, long amountMinor, String date) {
        return "{\"fromPersonId\":\"" + from + "\",\"toPersonId\":\"" + to + "\",\"amountMinor\":" + amountMinor
                + ",\"date\":\"" + date + "\"}";
    }

    /** The ids as a JSON list. */
    public static String ids(UUID... ids) {
        return Arrays.stream(ids).map(id -> "\"" + id + "\"").collect(Collectors.joining(",", "[", "]"));
    }
}
