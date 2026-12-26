package dev.bored.labs.expenses.service;

import dev.bored.labs.expenses.limits.Limits;
import dev.bored.labs.expenses.logic.Currencies;
import dev.bored.labs.expenses.logic.DebtSimplifier;
import dev.bored.labs.expenses.logic.PairwiseDebts;
import dev.bored.labs.expenses.logic.PairwiseDebts.Edge;
import dev.bored.labs.expenses.logic.SplitCalculator;
import dev.bored.labs.expenses.logic.Totals;
import dev.bored.labs.expenses.logic.Totals.Position;
import dev.bored.labs.expenses.logic.Transfer;
import dev.bored.labs.expenses.web.Dtos.CurrencyNet;
import dev.bored.labs.expenses.web.Dtos.CurrencyTotal;
import dev.bored.labs.expenses.web.GuestDtos.GuestComputeRequest;
import dev.bored.labs.expenses.web.GuestDtos.GuestComputeResponse;
import dev.bored.labs.expenses.web.GuestDtos.GuestExpense;
import dev.bored.labs.expenses.web.GuestDtos.GuestGroup;
import dev.bored.labs.expenses.web.GuestDtos.GuestGroupResult;
import dev.bored.labs.expenses.web.GuestDtos.GuestMemberBalance;
import dev.bored.labs.expenses.web.GuestDtos.GuestOwed;
import dev.bored.labs.expenses.web.GuestDtos.GuestPerson;
import dev.bored.labs.expenses.web.GuestDtos.GuestPersonResult;
import dev.bored.labs.expenses.web.GuestDtos.GuestSettlement;
import dev.bored.labs.expenses.web.GuestDtos.GuestSplitInput;
import dev.bored.labs.expenses.web.GuestDtos.GuestSplitRequest;
import dev.bored.labs.expenses.web.GuestDtos.GuestSplitResponse;
import dev.bored.labs.expenses.web.GuestDtos.GuestTransfer;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * The anonymous guest calculators: the same rules and the same numbers as the signed-in ledger, for a ledger that the
 * client keeps and sends whole. Nothing is stored, no database is read, and nothing that was sent is logged or repeated
 * in a refusal. People and groups are named by refs. The people count in the order the signed-in API lists them, the
 * guest's own person first and the others in the order sent, which is the order an import would give them, so that a
 * tie between two equally good ways to settle up is broken the same way before and after signing in.
 */
@Service
@RequiredArgsConstructor
public class GuestService {

    /** The position of the guest's own person, as the owner's own record is the first one of every list. */
    private static final long SELF = 0;

    private final Limits limits;

    /** What each participant of one expense owes, in the order of the participants. */
    public GuestSplitResponse split(GuestSplitRequest request) {
        Currencies.require(request.currency());
        List<GuestSplitInput> splits = request.splits();
        if (splits.size() > limits.guest().membersPerGroup()) {
            throw Problems.overGuestLimits();
        }
        if (hasRepeats(splits.stream().map(GuestSplitInput::ref).toList())) {
            throw Problems.duplicateParticipant();
        }
        long[] owed = SplitCalculator.compute(request.splitType(), request.amountMinor(),
                splits.stream().map(GuestSplitInput::value).toList());
        List<GuestOwed> shares = new ArrayList<>(owed.length);
        for (int i = 0; i < owed.length; i++) {
            shares.add(new GuestOwed(splits.get(i).ref(), owed[i]));
        }
        return new GuestSplitResponse(shares);
    }

    /** The balances and ways to settle up of every group, what every person is owed per currency, and the totals. */
    public GuestComputeResponse compute(GuestComputeRequest request) {
        requireWithinLimits(request);
        Map<String, Long> order = order(request);
        if (hasRepeats(request.groups().stream().map(GuestGroup::ref).toList())) {
            throw Problems.duplicateRef();
        }

        List<GuestGroupResult> results = new ArrayList<>();
        List<Position> positions = new ArrayList<>();
        Map<String, Map<String, Long>> byPerson = new HashMap<>();
        for (GuestGroup group : request.groups()) {
            Currencies.require(group.currency());
            Books books = book(group, order);
            results.add(books.result(group.ref()));
            positions.add(new Position(group.currency(), books.net(SELF)));
            books.nets().forEach((position, net) -> byPerson
                    .computeIfAbsent(books.members().refs().get(position), ref -> new TreeMap<>())
                    .merge(group.currency(), net, Long::sum));
        }
        List<GuestPersonResult> people = order.keySet().stream()
                .map(ref -> new GuestPersonResult(ref, byCurrency(byPerson.get(ref)))).toList();
        return new GuestComputeResponse(results, people, Totals.of(positions, CurrencyTotal::new));
    }

    private void requireWithinLimits(GuestComputeRequest request) {
        Limits.Guest max = limits.guest();
        int expenses = 0;
        int settlements = 0;
        boolean over = request.people().size() > max.people() || request.groups().size() > max.groups();
        for (GuestGroup group : request.groups()) {
            expenses += group.expenses().size();
            settlements += group.settlements().size();
            over |= group.memberRefs().size() > max.membersPerGroup()
                    || group.expenses().stream().anyMatch(expense -> expense.splits().size() > max.membersPerGroup());
        }
        if (over || expenses > max.expenses() || settlements > max.settlements()) {
            throw Problems.overGuestLimits();
        }
    }

    /** The position of every person, the guest's own first. Nothing at all when there are no people. */
    private static Map<String, Long> order(GuestComputeRequest request) {
        Map<String, Long> order = new LinkedHashMap<>();
        if (request.people().isEmpty()) {
            return order;
        }
        List<String> refs = request.people().stream().map(GuestPerson::ref).toList();
        if (hasRepeats(refs)) {
            throw Problems.duplicateRef();
        }
        if (!refs.contains(request.selfRef())) {
            throw Problems.selfNotAPerson();
        }
        order.put(request.selfRef(), SELF);
        for (String ref : refs) {
            if (!ref.equals(request.selfRef())) {
                order.put(ref, (long) order.size());
            }
        }
        return order;
    }

    private static Books book(GuestGroup group, Map<String, Long> order) {
        Map<Long, String> refs = new TreeMap<>();
        Map<String, Long> positions = new HashMap<>();
        for (String ref : group.memberRefs()) {
            Long position = order.get(ref);
            if (position == null) {
                throw Problems.memberNotAPerson();
            }
            if (positions.put(ref, position) != null) {
                throw Problems.duplicateRef();
            }
            refs.put(position, ref);
        }
        Books books = new Books(new Members(refs, positions));
        group.expenses().forEach(books::add);
        group.settlements().forEach(books::add);
        return books;
    }

    private static List<CurrencyNet> byCurrency(Map<String, Long> nets) {
        if (nets == null) {
            return List.of();
        }
        return nets.entrySet().stream().map(entry -> new CurrencyNet(entry.getKey(), entry.getValue())).toList();
    }

    private static boolean hasRepeats(Collection<String> refs) {
        return new HashSet<>(refs).size() != refs.size();
    }

    /**
     * The people of a group.
     *
     * @param refs      the ref of each member, by position
     * @param positions the position of each member, by ref
     */
    private record Members(Map<Long, String> refs, Map<String, Long> positions) {

        long position(String ref) {
            Long position = positions.get(ref);
            if (position == null) {
                throw Problems.personNotInGroup();
            }
            return position;
        }
    }

    /** The balances and the pairwise debts of one group, built up expense by expense and payment by payment. */
    private static final class Books {

        private final Members members;
        private final Map<Long, Long> nets = new TreeMap<>();
        private final List<Edge> debts = new ArrayList<>();

        Books(Members members) {
            this.members = members;
            members.refs().keySet().forEach(position -> nets.put(position, 0L));
        }

        Members members() {
            return members;
        }

        Map<Long, Long> nets() {
            return nets;
        }

        /** The balance of the person at this position, 0 when the person is not in the group. */
        long net(long position) {
            return nets.getOrDefault(position, 0L);
        }

        void add(GuestExpense expense) {
            long payer = members.position(expense.paidByRef());
            Set<Long> sharing = new HashSet<>();
            long total = 0;
            for (GuestOwed split : expense.splits()) {
                long person = members.position(split.ref());
                if (!sharing.add(person)) {
                    throw Problems.duplicateParticipant();
                }
                total += split.owedMinor();
                nets.merge(person, -split.owedMinor(), Long::sum);
                if (person != payer) {
                    debts.add(new Edge(person, payer, split.owedMinor()));
                }
            }
            if (total != expense.amountMinor()) {
                throw Problems.owedMismatch();
            }
            nets.merge(payer, expense.amountMinor(), Long::sum);
        }

        void add(GuestSettlement payment) {
            long from = members.position(payment.fromRef());
            long to = members.position(payment.toRef());
            if (from == to) {
                throw Problems.paymentToSelf();
            }
            nets.merge(from, payment.amountMinor(), Long::sum);
            nets.merge(to, -payment.amountMinor(), Long::sum);
            debts.add(new Edge(from, to, -payment.amountMinor()));
        }

        GuestGroupResult result(String ref) {
            List<GuestMemberBalance> balances = new ArrayList<>();
            members.refs().forEach((position, member) -> balances.add(new GuestMemberBalance(member, nets.get(position))));
            return new GuestGroupResult(ref, balances, transfers(DebtSimplifier.simplify(nets)),
                    transfers(PairwiseDebts.net(debts)));
        }

        private List<GuestTransfer> transfers(List<Transfer> transfers) {
            return transfers.stream()
                    .map(transfer -> new GuestTransfer(members.refs().get(transfer.from()),
                            members.refs().get(transfer.to()), transfer.amountMinor()))
                    .toList();
        }
    }
}
