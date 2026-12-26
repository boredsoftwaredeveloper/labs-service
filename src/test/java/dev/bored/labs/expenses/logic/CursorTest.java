package dev.bored.labs.expenses.logic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.bored.common.exception.InvalidRequestException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Base64;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class CursorTest {

    private static String encoded(String text) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(text.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void aCursorNamesTheIdItWasMadeFromAndIsSafeInAUrl() {
        for (long id : new long[] {1, 42, 9_007_199_254_740_993L, Long.MAX_VALUE - 1}) {
            String cursor = Cursor.encode(id);

            assertThat(Cursor.decode(cursor)).isEqualTo(id);
            assertThat(cursor).matches("[A-Za-z0-9_-]+");
        }
    }

    @Test
    void noCursorIsTheFirstPage() {
        assertThat(Cursor.decode(null)).isEqualTo(Cursor.FIRST_PAGE);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "!!!", "v1:5", "not base64 at all"})
    void aTextThatIsNotOneOfOurCursorsIsRefused(String cursor) {
        assertThatThrownBy(() -> Cursor.decode(cursor))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessage("That page cursor isn't valid.");
    }

    @ParameterizedTest
    @ValueSource(strings = {"v2:5", "v1:", "v1:0", "v1:-3", "v1:+3", "v1:007", "v1:1x", "v1: 5", "5",
            "v1:99999999999999999999"})
    void aCursorWithAnotherVersionOrAnIdThatIsNotACanonicalPositiveNumberIsRefused(String payload) {
        assertThatThrownBy(() -> Cursor.decode(encoded(payload))).isInstanceOf(InvalidRequestException.class);
    }

    @Test
    void aCursorOverTwoHundredCharactersIsRefused() {
        assertThatThrownBy(() -> Cursor.decode("A".repeat(201))).isInstanceOf(InvalidRequestException.class);
    }

    @Test
    void thePageSizeDefaultsToFiftyAndIsCappedIntoOneToTwoHundredNeverRejected() {
        assertThat(Cursor.pageSize(null)).isEqualTo(50);
        assertThat(Cursor.pageSize(10)).isEqualTo(10);
        assertThat(Cursor.pageSize(0)).isEqualTo(1);
        assertThat(Cursor.pageSize(-7)).isEqualTo(1);
        assertThat(Cursor.pageSize(200)).isEqualTo(200);
        assertThat(Cursor.pageSize(201)).isEqualTo(200);
        assertThat(Cursor.pageSize(Integer.MAX_VALUE)).isEqualTo(200);
    }

    @Test
    void aFullPageCarriesTheCursorOfItsLastItemAndTheExtraRowIsDropped() {
        Cursor.Page<String> page = Cursor.page(List.of(5L, 4L, 3L), 2, Long::longValue, id -> "item" + id);

        assertThat(page.items()).containsExactly("item5", "item4");
        assertThat(Cursor.decode(page.nextBefore())).isEqualTo(4);
    }

    @Test
    void aShortPageHasNoNextCursor() {
        assertThat(Cursor.page(List.of(5L, 4L), 2, Long::longValue, String::valueOf).nextBefore()).isNull();
        assertThat(Cursor.page(List.<Long>of(), 2, Long::longValue, String::valueOf).items()).isEmpty();
    }

    @Test
    void aDatedCursorNamesTheDateTheTimeOfCreationAndTheIdToTheMicrosecondAndIsSafeInAUrl() {
        Instant created = Instant.parse("2026-12-25T10:15:30.123456Z");

        String cursor = Cursor.encode(LocalDate.of(2026, 12, 22), created, 42);
        Cursor.Dated position = Cursor.decodeDated(cursor);

        assertThat(position.day()).isEqualTo(LocalDate.of(2026, 12, 22));
        assertThat(position.created()).isEqualTo(created);
        assertThat(position.id()).isEqualTo(42);
        assertThat(cursor).matches("[A-Za-z0-9_-]+");
    }

    @Test
    void noDatedCursorIsTheFirstPageAndItIsPastTheNewestDateAnExpenseCanHave() {
        assertThat(Cursor.decodeDated(null)).isEqualTo(Cursor.FIRST_DATED_PAGE);
        assertThat(Cursor.FIRST_DATED_PAGE.day()).isEqualTo(Dates.LATEST.plusDays(1));
    }

    @Test
    void aFullDatedPageCarriesTheCursorOfItsLastItem() {
        Instant created = Instant.parse("2026-12-25T10:15:30.000001Z");
        Cursor.Page<String> page = Cursor.pageBy(List.of(3L, 2L, 1L), 2,
                id -> Cursor.encode(LocalDate.of(2026, 12, 22), created, id), String::valueOf);

        assertThat(page.items()).containsExactly("3", "2");
        assertThat(Cursor.decodeDated(page.nextBefore()).id()).isEqualTo(2);
    }

    @Test
    void aCursorIsOnlyReadAsTheKindItWasMadeAs() {
        Instant created = Instant.parse("2026-12-25T10:15:30Z");
        LocalDate day = LocalDate.of(2026, 12, 22);

        assertThatThrownBy(() -> Cursor.decodeDated(Cursor.encode(5))).isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> Cursor.decode(Cursor.encode(day, created, 5))).isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> Cursor.decodeFeed(Cursor.encode(day, created, 5))).isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> Cursor.decodeDated(Cursor.encode(day, created, Cursor.Feed.PAYMENT, 5)))
                .isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> Cursor.decode(Cursor.encode(day, created, Cursor.Feed.EXPENSE, 5)))
                .isInstanceOf(InvalidRequestException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"v1:5", "v2:", "v2:20000:1", "v2:20000:1:2:3", "v2:0:1:1", "v2:20000:0:1", "v2:20000:1:0",
            "v2:-20000:1:1", "v2:020000:1:1", "v2:20000:1:x", "v2:20000:+1:1", "v2: 20000:1:1", "v2:20000:1:99999999999999999999"})
    void aDatedCursorThatIsNotACanonicalDateTimeAndIdIsRefused(String payload) {
        assertThatThrownBy(() -> Cursor.decodeDated(encoded(payload)))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessage("That page cursor isn't valid.");
    }

    @Test
    void aDatedCursorOutsideTheDateWindowOrFarInTheFutureIsRefused() {
        long beforeTheWindow = Dates.EARLIEST.minusDays(1).toEpochDay();
        long afterTheWindow = Dates.LATEST.plusDays(1).toEpochDay();
        long year2200 = LocalDate.of(2200, 1, 1).toEpochDay() * 86_400_000_000L;

        for (String payload : new String[] {"v2:" + beforeTheWindow + ":1:1", "v2:" + afterTheWindow + ":1:1",
                "v2:20000:" + (year2200 + 1) + ":1", "v2:20000:" + Long.MAX_VALUE + ":1"}) {
            assertThatThrownBy(() -> Cursor.decodeDated(encoded(payload))).as(payload).isInstanceOf(InvalidRequestException.class);
        }
        assertThat(Cursor.decodeDated(encoded("v2:" + Dates.EARLIEST.toEpochDay() + ":1:1")).day()).isEqualTo(Dates.EARLIEST);
        assertThat(Cursor.decodeDated(encoded("v2:" + Dates.LATEST.toEpochDay() + ":" + year2200 + ":1")).day())
                .isEqualTo(Dates.LATEST);
    }

    @Test
    void anActivityCursorNamesTheDateTheTimeOfCreationTheKindAndTheId() {
        Instant created = Instant.parse("2026-12-25T10:15:30.123456Z");

        String cursor = Cursor.encode(LocalDate.of(2026, 12, 22), created, Cursor.Feed.PAYMENT, 42);
        Cursor.Feed position = Cursor.decodeFeed(cursor);

        assertThat(position.at().day()).isEqualTo(LocalDate.of(2026, 12, 22));
        assertThat(position.at().created()).isEqualTo(created);
        assertThat(position.at().id()).isEqualTo(42);
        assertThat(position.kind()).isEqualTo(Cursor.Feed.PAYMENT);
        assertThat(cursor).matches("[A-Za-z0-9_-]+");
        assertThat(Cursor.decodeFeed(Cursor.encode(LocalDate.of(2026, 12, 22), created, Cursor.Feed.EXPENSE, 7)).kind())
                .isEqualTo(Cursor.Feed.EXPENSE);
    }

    @Test
    void noActivityCursorIsTheFirstPageAndItIsPastTheNewestDateAnItemCanHave() {
        assertThat(Cursor.decodeFeed(null)).isEqualTo(Cursor.FIRST_FEED_PAGE);
        assertThat(Cursor.FIRST_FEED_PAGE.at().day()).isEqualTo(Dates.LATEST.plusDays(1));
    }

    @Test
    void ofItemsCreatedAtTheSameMomentThePaymentIsNewerAndTheIdBoundsFollowFromIt() {
        Cursor.Dated at = new Cursor.Dated(20_000, 5, 42);
        Cursor.Feed afterAPayment = new Cursor.Feed(at, Cursor.Feed.PAYMENT);
        Cursor.Feed afterAnExpense = new Cursor.Feed(at, Cursor.Feed.EXPENSE);

        assertThat(afterAPayment.idBound(Cursor.Feed.PAYMENT)).as("older payments of that moment").isEqualTo(42);
        assertThat(afterAPayment.idBound(Cursor.Feed.EXPENSE)).as("every expense of that moment is older")
                .isEqualTo(Long.MAX_VALUE);
        assertThat(afterAnExpense.idBound(Cursor.Feed.EXPENSE)).as("older expenses of that moment").isEqualTo(42);
        assertThat(afterAnExpense.idBound(Cursor.Feed.PAYMENT)).as("no payment of that moment is older").isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"v1:5", "v2:20000:1:10", "v3:", "v3:20000:1:1", "v3:20000:1:1:10:5", "v3:0:1:1:10",
            "v3:20000:0:1:10", "v3:20000:1:1:0", "v3:20000:1:-1:10", "v3:20000:1:2:10", "v3:20000:1:01:10",
            "v3:20000:1:+1:10", "v3:20000:1: 1:10", "v3:20000:1:x:10", "v3:20000:1:1:x", "v3:020000:1:1:10",
            "v3:20000:1:1:99999999999999999999"})
    void anActivityCursorThatIsNotACanonicalDateTimeKindAndIdIsRefused(String payload) {
        assertThatThrownBy(() -> Cursor.decodeFeed(encoded(payload)))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessage("That page cursor isn't valid.");
    }

    @Test
    void anActivityCursorOutsideTheDateWindowOrFarInTheFutureIsRefused() {
        long year2200 = LocalDate.of(2200, 1, 1).toEpochDay() * 86_400_000_000L;

        for (String payload : new String[] {"v3:" + Dates.EARLIEST.minusDays(1).toEpochDay() + ":1:0:1",
                "v3:" + Dates.LATEST.plusDays(1).toEpochDay() + ":1:0:1", "v3:20000:" + (year2200 + 1) + ":0:1"}) {
            assertThatThrownBy(() -> Cursor.decodeFeed(encoded(payload))).as(payload).isInstanceOf(InvalidRequestException.class);
        }
        assertThat(Cursor.decodeFeed(encoded("v3:" + Dates.LATEST.toEpochDay() + ":" + year2200 + ":1:1")).at().day())
                .isEqualTo(Dates.LATEST);
    }
}
