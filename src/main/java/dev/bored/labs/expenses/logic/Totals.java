package dev.bored.labs.expenses.logic;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * The owner's position per currency over their groups, one routine for the signed-in overview and the guest
 * calculator, so that both add the same way.
 */
public final class Totals {

    private Totals() {
    }

    /**
     * What the owner is owed or owes in one group.
     *
     * @param balanceMinor positive when the owner is owed, negative when the owner owes; 0 when the owner is not a member
     */
    public record Position(String currency, long balanceMinor) {
    }

    /** Makes the answer of one currency, so that each caller gets its own record. */
    @FunctionalInterface
    public interface Maker<T> {

        T make(String currency, long owedToMeMinor, long iOweMinor);
    }

    /**
     * What the owner is owed in the groups where the balance is positive, and what the owner owes, as a positive number,
     * in the groups where it is negative: added up per currency, never set against each other, in order of currency code.
     * A currency appears once a group has it, also when every balance in it is zero.
     */
    public static <T> List<T> of(List<Position> positions, Maker<T> maker) {
        Map<String, long[]> byCurrency = new TreeMap<>();
        for (Position position : positions) {
            long[] total = byCurrency.computeIfAbsent(position.currency(), currency -> new long[2]);
            if (position.balanceMinor() > 0) {
                total[0] += position.balanceMinor();
            } else {
                total[1] -= position.balanceMinor();
            }
        }
        return byCurrency.entrySet().stream()
                .map(entry -> maker.make(entry.getKey(), entry.getValue()[0], entry.getValue()[1]))
                .toList();
    }
}
