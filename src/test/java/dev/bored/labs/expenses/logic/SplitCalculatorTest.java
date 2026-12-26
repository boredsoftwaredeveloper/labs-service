package dev.bored.labs.expenses.logic;

import static org.assertj.core.api.Assertions.assertThat;

import dev.bored.common.exception.InvalidRequestException;
import dev.bored.labs.expenses.domain.SplitType;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;

class SplitCalculatorTest {

    /** The values of a split; unlike {@code List.of} the list may hold nulls. */
    private static List<Long> values(Long... values) {
        return new ArrayList<>(Arrays.asList(values));
    }

    private static List<Long> nulls(int participants) {
        return new ArrayList<>(Collections.nCopies(participants, (Long) null));
    }

    private static long[] split(SplitType type, long amountMinor, List<Long> values) {
        return SplitCalculator.compute(type, amountMinor, values);
    }

    /** The message of the 400 that a split is refused with. */
    private static String refusal(SplitType type, long amountMinor, List<Long> values) {
        try {
            split(type, amountMinor, values);
        } catch (InvalidRequestException refused) {
            return refused.getMessage();
        }
        throw new AssertionError("the split was not refused");
    }

    @Test
    void equalSplitGivesTheEarlierParticipantsTheExtraUnitsWhenAllRemaindersTie() {
        assertThat(split(SplitType.EQUAL, 10_001, nulls(3))).containsExactly(3_334, 3_334, 3_333);
        assertThat(split(SplitType.EQUAL, 100, nulls(3))).containsExactly(34, 33, 33);
        assertThat(split(SplitType.EQUAL, 2, nulls(3))).containsExactly(1, 1, 0);
        assertThat(split(SplitType.EQUAL, 1, nulls(3))).containsExactly(1, 0, 0);
    }

    @Test
    void exactSplitOwesTheValues() {
        assertThat(split(SplitType.EXACT, 12_000, values(7_000L, 3_000L, 2_000L))).containsExactly(7_000, 3_000, 2_000);
        assertThat(split(SplitType.EXACT, 100, values(100L, 0L))).containsExactly(100, 0);
    }

    @Test
    void percentSplitUsesBasisPointsAndTheLargestRemaindersWin() {
        // 9999 x 3334 and 9999 x 3333 leave remainders 6666 and 6667: the two 6667 win the two spare units.
        assertThat(split(SplitType.PERCENT, 9_999, values(3_334L, 3_333L, 3_333L))).containsExactly(3_333, 3_333, 3_333);
        assertThat(split(SplitType.PERCENT, 100, values(3_334L, 3_333L, 3_333L))).containsExactly(34, 33, 33);
        assertThat(split(SplitType.PERCENT, 100, values(10_000L, 0L))).containsExactly(100, 0);
    }

    @Test
    void sharesSplitIsProportionalAndTheLargestRemainderWinsBeforeTheOrderOfTheList() {
        assertThat(split(SplitType.SHARES, 10_000, values(1L, 2L, 4L))).containsExactly(1_429, 2_857, 5_714);
        assertThat(split(SplitType.SHARES, 1, values(1L, 2L))).containsExactly(0, 1);
        assertThat(split(SplitType.SHARES, 1, values(2L, 1L))).containsExactly(1, 0);
    }

    @Test
    void aParticipantWithoutSharesNeverReceivesALeftOverUnit() {
        assertThat(split(SplitType.SHARES, 101, values(0L, 1L, 1L))).containsExactly(0, 51, 50);
        assertThat(split(SplitType.SHARES, 10, values(0L, 0L, 5L))).containsExactly(0, 0, 10);
    }

    @Test
    void aSingleParticipantOwesTheWholeAmount() {
        assertThat(split(SplitType.EQUAL, 7, nulls(1))).containsExactly(7);
        assertThat(split(SplitType.SHARES, 7, values(3L))).containsExactly(7);
    }

    @Test
    void theLargestAmountWithTheLargestWeightsStaysExact() {
        long[] equal = split(SplitType.SHARES, Money.MAX_MINOR, Collections.nCopies(30, SplitCalculator.MAX_SHARES));
        assertThat(Arrays.stream(equal).sum()).isEqualTo(Money.MAX_MINOR);
        assertThat(equal).startsWith(3_333_333_334L, 3_333_333_334L).endsWith(3_333_333_333L);

        long[] lopsided = split(SplitType.SHARES, Money.MAX_MINOR, values(1_000_000L, 999_999L, 1L));
        assertThat(lopsided).containsExactly(50_000_000_000L, 49_999_950_000L, 50_000L);

        assertThat(split(SplitType.PERCENT, Money.MAX_MINOR, values(10_000L))).containsExactly(Money.MAX_MINOR);
        assertThat(split(SplitType.EXACT, Money.MAX_MINOR, values(Money.MAX_MINOR))).containsExactly(Money.MAX_MINOR);
    }

    @Test
    void anAmountOutOfRangeIsRefused() {
        String message = "The amount must be a whole number from 1 to 100000000000.";

        assertThat(refusal(SplitType.EQUAL, 0, nulls(2))).isEqualTo(message);
        assertThat(refusal(SplitType.EQUAL, -5, nulls(2))).isEqualTo(message);
        assertThat(refusal(SplitType.EQUAL, Money.MAX_MINOR + 1, nulls(2))).isEqualTo(message);
    }

    @Test
    void aSplitWithNobodyInItIsRefused() {
        for (SplitType type : SplitType.values()) {
            assertThat(refusal(type, 100, new ArrayList<>())).isEqualTo("Choose at least one person to split with.");
        }
    }

    @Test
    void anEqualSplitTakesNoValues() {
        assertThat(refusal(SplitType.EQUAL, 100, values(null, 1L))).isEqualTo("An equal split takes no values. Leave them out.");
        assertThat(refusal(SplitType.EQUAL, 100, values(0L, 0L))).isEqualTo("An equal split takes no values. Leave them out.");
    }

    @Test
    void everyOtherSplitNeedsAValueForEveryone() {
        String message = "Give every person a value for this kind of split.";

        assertThat(refusal(SplitType.EXACT, 100, values(100L, null))).isEqualTo(message);
        assertThat(refusal(SplitType.PERCENT, 100, values(10_000L, null))).isEqualTo(message);
        assertThat(refusal(SplitType.SHARES, 100, values(null, 1L))).isEqualTo(message);
    }

    @Test
    void exactAmountsMustBeInRangeAndAddUpToTheAmount() {
        assertThat(refusal(SplitType.EXACT, 100, values(60L, 30L))).isEqualTo("The amounts must add up to the amount of the expense.");
        assertThat(refusal(SplitType.EXACT, 100, values(60L, 50L))).isEqualTo("The amounts must add up to the amount of the expense.");
        String range = "Each amount must be a whole number from 0 to 100000000000.";
        assertThat(refusal(SplitType.EXACT, 100, values(-1L, 101L))).isEqualTo(range);
        assertThat(refusal(SplitType.EXACT, 100, values(Money.MAX_MINOR + 1, 0L))).isEqualTo(range);
    }

    @Test
    void percentagesMustBeInRangeAndAddUpToTenThousandBasisPoints() {
        assertThat(refusal(SplitType.PERCENT, 100, values(5_000L, 4_999L))).isEqualTo("The percentages must add up to 10000 basis points (100%).");
        assertThat(refusal(SplitType.PERCENT, 100, values(5_000L, 5_001L))).isEqualTo("The percentages must add up to 10000 basis points (100%).");
        String range = "Each percentage must be a whole number of basis points from 0 to 10000.";
        assertThat(refusal(SplitType.PERCENT, 100, values(10_001L, -1L))).isEqualTo(range);
        assertThat(refusal(SplitType.PERCENT, 100, values(-1L, 10_001L))).isEqualTo(range);
    }

    @Test
    void sharesMustBeInRangeAndNotAllZero() {
        assertThat(refusal(SplitType.SHARES, 100, values(0L, 0L))).isEqualTo("At least one person needs a share above zero.");
        String range = "Each number of shares must be a whole number from 0 to 1000000.";
        assertThat(refusal(SplitType.SHARES, 100, values(1_000_001L, 1L))).isEqualTo(range);
        assertThat(refusal(SplitType.SHARES, 100, values(-1L, 1L))).isEqualTo(range);
        assertThat(split(SplitType.SHARES, 100, values(1_000_000L, 1L))).hasSize(2);
    }

    @Test
    void aRefusalNeverRepeatsWhatTheCallerSent() {
        String message = refusal(SplitType.EXACT, 123_456, values(777_001L, 888_002L));

        assertThat(message).doesNotContain("123456", "777001", "888002");
    }
}
