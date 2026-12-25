package dev.bored.labs.expenses.logic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.bored.common.exception.InvalidRequestException;
import java.nio.charset.StandardCharsets;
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
}
