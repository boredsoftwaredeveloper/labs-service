package dev.bored.labs.expenses.logic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.bored.common.exception.InvalidRequestException;
import dev.bored.labs.expenses.domain.SplitType;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Runs the golden vectors of {@code vectors/split-vectors.json}: the contract's worked examples and the edge cases of the
 * rounding. The file is plain JSON so that other code that needs the same numbers can read it too.
 */
class SplitVectorsTest {

    private static final String FILE = "/vectors/split-vectors.json";

    /** One line of the file: {@code owedMinor} for an accepted split, {@code rejected} for one that must be a 400. */
    record Vector(String name, SplitType splitType, long amountMinor, List<Long> values, long[] owedMinor,
                  Boolean rejected) {

        boolean isRejected() {
            return Boolean.TRUE.equals(rejected);
        }
    }

    record Vectors(String description, List<Vector> vectors) {
    }

    private static List<Vector> load() throws IOException {
        try (InputStream file = SplitVectorsTest.class.getResourceAsStream(FILE)) {
            assertThat(file).as(FILE).isNotNull();
            return new ObjectMapper().readValue(file, Vectors.class).vectors();
        }
    }

    static Stream<Arguments> vectors() throws IOException {
        return load().stream().map(vector -> Arguments.of(vector.name(), vector));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("vectors")
    void everyVectorIsComputedOrRefusedAsTheFileSays(String name, Vector vector) {
        if (vector.isRejected()) {
            assertThatThrownBy(() -> SplitCalculator.compute(vector.splitType(), vector.amountMinor(), vector.values()))
                    .as(name).isInstanceOf(InvalidRequestException.class);
        } else {
            assertThat(SplitCalculator.compute(vector.splitType(), vector.amountMinor(), vector.values()))
                    .as(name).containsExactly(vector.owedMinor());
        }
    }

    @Test
    void theFileCoversEverySplitTypeAcceptedAndRefused() throws IOException {
        List<Vector> vectors = load();

        assertThat(vectors).hasSizeGreaterThanOrEqualTo(45);
        for (SplitType type : SplitType.values()) {
            assertThat(vectors).as("accepted " + type)
                    .anyMatch(vector -> vector.splitType() == type && !vector.isRejected());
            assertThat(vectors).as("refused " + type)
                    .anyMatch(vector -> vector.splitType() == type && vector.isRejected());
        }
    }

    @Test
    void theOwedAmountsOfAnAcceptedVectorAddUpToItsAmountAndMatchItsParticipants() throws IOException {
        for (Vector vector : load()) {
            if (!vector.isRejected()) {
                assertThat(Arrays.stream(vector.owedMinor()).sum()).as(vector.name()).isEqualTo(vector.amountMinor());
                assertThat(vector.owedMinor()).as(vector.name()).hasSameSizeAs(vector.values());
            }
        }
    }
}
