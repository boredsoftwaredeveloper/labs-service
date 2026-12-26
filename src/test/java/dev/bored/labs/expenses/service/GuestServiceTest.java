package dev.bored.labs.expenses.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.groups.Tuple.tuple;

import dev.bored.common.exception.InvalidRequestException;
import dev.bored.labs.expenses.domain.SplitType;
import dev.bored.labs.expenses.limits.Limits;
import dev.bored.labs.expenses.web.GuestDtos.GuestComputeRequest;
import dev.bored.labs.expenses.web.GuestDtos.GuestComputeResponse;
import dev.bored.labs.expenses.web.GuestDtos.GuestExpense;
import dev.bored.labs.expenses.web.GuestDtos.GuestGroup;
import dev.bored.labs.expenses.web.GuestDtos.GuestGroupResult;
import dev.bored.labs.expenses.web.GuestDtos.GuestOwed;
import dev.bored.labs.expenses.web.GuestDtos.GuestPerson;
import dev.bored.labs.expenses.web.GuestDtos.GuestSettlement;
import dev.bored.labs.expenses.web.GuestDtos.GuestSplitInput;
import dev.bored.labs.expenses.web.GuestDtos.GuestSplitRequest;
import dev.bored.labs.expenses.web.GuestDtos.GuestTransfer;
import java.util.Collections;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** The guest calculators without the web: the numbers of the contract's Goa trip and every rule between the parts. */
class GuestServiceTest {

    private static final String ONCE = "Each ref can be used only once.";
    private static final String NOT_MEMBER = "Everyone named must be a member of the group.";
    private static final String OVER = "That is more than guest mode allows.";

    private final GuestService service = new GuestService(new Limits(200, 50, 30, 5_000, 1_000, 2_000, 16_384, 131_072,
            new Limits.Guest(131_072, 15, 5, 15, 150, 75)));

    private static GuestOwed owed(String ref, long minor) {
        return new GuestOwed(ref, minor);
    }

    private static GuestExpense expense(String payer, long amount, GuestOwed... splits) {
        return new GuestExpense(payer, amount, List.of(splits));
    }

    private static GuestSettlement payment(String from, String to, long amount) {
        return new GuestSettlement(from, to, amount);
    }

    private static GuestGroup group(String ref, List<String> members, List<GuestExpense> expenses,
                                    List<GuestSettlement> payments) {
        return new GuestGroup(ref, "INR", members, expenses, payments);
    }

    private static GuestComputeRequest ledger(String self, List<String> people, GuestGroup... groups) {
        return new GuestComputeRequest(self, people.stream().map(GuestPerson::new).toList(), List.of(groups));
    }

    private static List<String> refs(int count) {
        return IntStream.range(0, count).mapToObj(i -> "p" + i).toList();
    }

    /** The contract's Goa trip: four expenses and a payment between three people. */
    private static GuestGroup goa() {
        return group("goa", List.of("asha", "ben", "chen"), List.of(
                        expense("asha", 10_001, owed("asha", 3_334), owed("ben", 3_334), owed("chen", 3_333)),
                        expense("ben", 12_000, owed("asha", 7_000), owed("ben", 3_000), owed("chen", 2_000)),
                        expense("chen", 9_999, owed("asha", 3_333), owed("ben", 3_333), owed("chen", 3_333)),
                        expense("asha", 10_000, owed("asha", 1_429), owed("ben", 2_857), owed("chen", 5_714))),
                List.of(payment("chen", "asha", 4_381)));
    }

    private static List<String> nets(GuestGroupResult result) {
        return result.balances().stream().map(balance -> balance.ref() + ":" + balance.netMinor()).toList();
    }

    private static List<String> transfers(List<GuestTransfer> transfers) {
        return transfers.stream()
                .map(transfer -> transfer.fromRef() + ">" + transfer.toRef() + ":" + transfer.amountMinor()).toList();
    }

    private void assertRefused(GuestComputeRequest request, String message) {
        assertThatThrownBy(() -> service.compute(request))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessage(message);
    }

    @Test
    void theGoaTripHasTheNumbersOfTheContract() {
        GuestComputeResponse answer = service.compute(ledger("asha", List.of("asha", "ben", "chen"), goa()));

        GuestGroupResult result = answer.groups().get(0);
        assertThat(result.ref()).isEqualTo("goa");
        assertThat(nets(result)).containsExactly("asha:524", "ben:-524", "chen:0");
        assertThat(transfers(result.simplified())).containsExactly("ben>asha:524");
        assertThat(transfers(result.original())).containsExactly("ben>chen:1333", "chen>asha:1333", "asha>ben:809");
        assertThat(answer.people()).extracting("ref").containsExactly("asha", "ben", "chen");
        assertThat(answer.people().get(0).byCurrency()).extracting("currency", "netMinor")
                .containsExactly(tuple("INR", 524L));
        assertThat(answer.totals()).extracting("currency", "owedToMeMinor", "iOweMinor")
                .containsExactly(tuple("INR", 524L, 0L));
    }

    @Test
    void anEmptyLedgerIsValidAndHasNothingToShow() {
        GuestComputeResponse answer = service.compute(ledger("me", List.of()));

        assertThat(answer.groups()).isEmpty();
        assertThat(answer.people()).isEmpty();
        assertThat(answer.totals()).isEmpty();
    }

    @Test
    void thePeopleComeBackWithTheGuestsOwnPersonFirstAndTheOthersInTheOrderSent() {
        GuestComputeResponse answer = service.compute(ledger("chen", List.of("ben", "chen", "asha"),
                group("goa", List.of("asha", "ben", "chen"), List.of(), List.of())));

        assertThat(answer.people()).extracting("ref").containsExactly("chen", "ben", "asha");
        assertThat(nets(answer.groups().get(0))).containsExactly("chen:0", "ben:0", "asha:0");
    }

    @Test
    void aPersonInNoGroupHasNoCurrenciesAndAPersonInTwoGroupsOfOneCurrencyHasTheirSum() {
        List<String> pair = List.of("asha", "ben");
        GuestGroup trip = group("trip", pair, List.of(expense("asha", 1_000, owed("asha", 500), owed("ben", 500))), List.of());
        GuestGroup flat = new GuestGroup("flat", "USD", pair,
                List.of(expense("ben", 300, owed("asha", 100), owed("ben", 200))), List.of());
        GuestGroup dinner = group("dinner", pair, List.of(expense("asha", 200, owed("ben", 200))), List.of());

        GuestComputeResponse answer = service.compute(ledger("asha", List.of("asha", "ben", "chen"), trip, flat, dinner));

        assertThat(answer.people()).extracting("ref").containsExactly("asha", "ben", "chen");
        assertThat(answer.people().get(0).byCurrency()).extracting("currency", "netMinor")
                .containsExactly(tuple("INR", 700L), tuple("USD", -100L));
        assertThat(answer.people().get(1).byCurrency()).extracting("currency", "netMinor")
                .containsExactly(tuple("INR", -700L), tuple("USD", 100L));
        assertThat(answer.people().get(2).byCurrency()).as("in no group").isEmpty();
        assertThat(answer.totals()).extracting("currency", "owedToMeMinor", "iOweMinor")
                .containsExactly(tuple("INR", 700L, 0L), tuple("USD", 0L, 100L));
    }

    @Test
    void aGroupTheGuestIsNotInStillCountsItsCurrencyInTheTotalsWithNothingOwed() {
        GuestGroup others = new GuestGroup("others", "EUR", List.of("ben", "chen"),
                List.of(expense("ben", 600, owed("ben", 300), owed("chen", 300))), List.of());

        GuestComputeResponse answer = service.compute(ledger("asha", List.of("asha", "ben", "chen"), others));

        assertThat(answer.totals()).extracting("currency", "owedToMeMinor", "iOweMinor")
                .containsExactly(tuple("EUR", 0L, 0L));
    }

    @Test
    void aLedgerThatBreaksARuleBetweenItsPartsIsRefusedWithAFixedSentence() {
        List<String> three = List.of("asha", "ben", "chen");
        List<String> pair = List.of("asha", "ben");
        GuestGroup empty = group("goa", three, List.of(), List.of());

        assertRefused(ledger("asha", List.of("asha", "ben", "asha")), ONCE);
        assertRefused(ledger("zed", three), "selfRef must be one of the people.");
        assertRefused(ledger("asha", three, empty, empty), ONCE);
        assertRefused(ledger("asha", three, group("goa", List.of("asha", "ben", "ben"), List.of(), List.of())), ONCE);
        assertRefused(ledger("asha", three, group("goa", List.of("asha", "zed"), List.of(), List.of())),
                "Every member of a group must be one of the people.");
        assertRefused(ledger("asha", three, group("goa", pair, List.of(expense("chen", 100, owed("asha", 100))), List.of())),
                NOT_MEMBER);
        assertRefused(ledger("asha", three,
                group("goa", pair, List.of(expense("asha", 100, owed("asha", 50), owed("chen", 50))), List.of())), NOT_MEMBER);
        assertRefused(ledger("asha", three,
                group("goa", pair, List.of(expense("asha", 100, owed("asha", 50), owed("asha", 50))), List.of())),
                "Each person can appear only once in the split.");
        assertRefused(ledger("asha", three,
                group("goa", pair, List.of(expense("asha", 100, owed("asha", 50), owed("ben", 49))), List.of())),
                "The owed amounts must add up to the amount of the expense.");
        assertRefused(ledger("asha", three, group("goa", pair, List.of(), List.of(payment("ben", "ben", 100)))),
                "A payment needs two different people.");
        assertRefused(ledger("asha", three, group("goa", pair, List.of(), List.of(payment("ben", "chen", 100)))), NOT_MEMBER);
        assertRefused(ledger("asha", three, new GuestGroup("goa", "XXZ", three, List.of(), List.of())),
                "That currency isn't recognised.");
    }

    @Test
    void aRefusalNeverRepeatsARefOrAnAmount() {
        GuestComputeRequest request = ledger("asha", List.of("secret-ref", "asha"),
                group("goa", List.of("secret-ref", "ghost"),
                        List.of(expense("secret-ref", 98_765, owed("secret-ref", 98_765))), List.of()));

        assertThatThrownBy(() -> service.compute(request))
                .isInstanceOf(InvalidRequestException.class)
                .message().doesNotContain("secret-ref").doesNotContain("ghost").doesNotContain("98765");
    }

    @Test
    void aLedgerExactlyAtTheGuestLimitsIsAccepted() {
        List<String> fifteen = refs(15);
        GuestOwed[] everyone = fifteen.stream().map(ref -> owed(ref, 10)).toArray(GuestOwed[]::new);
        List<GuestExpense> thirty = Collections.nCopies(30, expense("p0", 150, everyone));
        List<GuestSettlement> fifteenPayments = Collections.nCopies(15, payment("p1", "p0", 5));
        GuestGroup[] five = IntStream.range(0, 5)
                .mapToObj(i -> group("g" + i, fifteen, thirty, fifteenPayments)).toArray(GuestGroup[]::new);

        assertThat(service.compute(ledger("p0", fifteen, five)).groups()).hasSize(5);
    }

    @Test
    void oneMoreOfAnythingBeyondTheGuestLimitsIsRefused() {
        List<String> fifteen = refs(15);
        List<String> sixteen = refs(16);
        GuestGroup[] six = IntStream.range(0, 6).mapToObj(i -> group("g" + i, fifteen, List.of(), List.of()))
                .toArray(GuestGroup[]::new);
        GuestExpense small = expense("p0", 10, owed("p0", 10));
        GuestOwed[] sixteenSplits = sixteen.stream().map(ref -> owed(ref, 1)).toArray(GuestOwed[]::new);

        assertRefused(ledger("p0", sixteen), OVER);
        assertRefused(ledger("p0", fifteen, six), OVER);
        assertRefused(ledger("p0", fifteen, group("g", sixteen, List.of(), List.of())), OVER);
        assertRefused(ledger("p0", fifteen, group("g", fifteen, Collections.nCopies(151, small), List.of())), OVER);
        assertRefused(ledger("p0", fifteen,
                group("g", fifteen, List.of(), Collections.nCopies(76, payment("p1", "p0", 5)))), OVER);
        assertRefused(ledger("p0", fifteen, group("g", fifteen, List.of(expense("p0", 16, sixteenSplits)), List.of())), OVER);
    }

    @Test
    void theExpensesAndPaymentsAreCountedOverTheWholeLedgerNotPerGroup() {
        List<String> fifteen = refs(15);
        GuestExpense small = expense("p0", 10, owed("p0", 10));
        GuestGroup first = group("g0", fifteen, Collections.nCopies(100, small), List.of());
        GuestGroup second = group("g1", fifteen, Collections.nCopies(51, small), List.of());

        assertRefused(ledger("p0", fifteen, first, second), OVER);
    }

    @Test
    void aSplitGivesTheOwedAmountOfEveryoneInTheOrderSent() {
        GuestSplitRequest request = new GuestSplitRequest("INR", 10_001L, SplitType.EQUAL,
                List.of(new GuestSplitInput("asha", null), new GuestSplitInput("ben", null), new GuestSplitInput("chen", null)));

        assertThat(service.split(request).owed()).extracting("ref", "owedMinor")
                .containsExactly(tuple("asha", 3_334L), tuple("ben", 3_334L), tuple("chen", 3_333L));
    }

    @Test
    void aSplitThatBreaksARuleIsRefusedWithAFixedSentence() {
        List<GuestSplitInput> two = List.of(new GuestSplitInput("asha", null), new GuestSplitInput("ben", null));
        List<GuestSplitInput> twice = List.of(new GuestSplitInput("asha", null), new GuestSplitInput("asha", null));
        List<GuestSplitInput> sixteen = refs(16).stream().map(ref -> new GuestSplitInput(ref, null)).toList();

        assertThatThrownBy(() -> service.split(new GuestSplitRequest("XXZ", 100L, SplitType.EQUAL, two)))
                .hasMessage("That currency isn't recognised.");
        assertThatThrownBy(() -> service.split(new GuestSplitRequest("INR", 100L, SplitType.EQUAL, twice)))
                .hasMessage("Each person can appear only once in the split.");
        assertThatThrownBy(() -> service.split(new GuestSplitRequest("INR", 100L, SplitType.EQUAL, sixteen)))
                .hasMessage(OVER);
        assertThatThrownBy(() -> service.split(new GuestSplitRequest("INR", 100L, SplitType.EXACT, two)))
                .hasMessage("Give every person a value for this kind of split.");
    }
}
