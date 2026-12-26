package dev.bored.labs.expenses.service;

import dev.bored.labs.expenses.logic.DebtSimplifier;
import dev.bored.labs.expenses.logic.PairwiseDebts;
import dev.bored.labs.expenses.logic.PairwiseDebts.Edge;
import dev.bored.labs.expenses.logic.Transfer;
import dev.bored.labs.expenses.repo.ExpenseSplitRepository;
import dev.bored.labs.expenses.repo.GroupRepository;
import dev.bored.labs.expenses.repo.GroupRepository.BalanceRow;
import dev.bored.labs.expenses.repo.SettlementRepository;
import dev.bored.labs.expenses.web.ExpenseDtos.GroupBalancesDto;
import dev.bored.labs.expenses.web.ExpenseDtos.MemberBalanceDto;
import dev.bored.labs.expenses.web.ExpenseDtos.TransferDto;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * Who owes what in a group and the ways to settle up, computed on every read. The balances are the ones of the
 * {@code member_net} view, the same ones the lists of groups and people show; the transfers come from them and from the
 * pairwise debts. The reads share no transaction, so a change made at the same moment by the same account could land
 * between them: the debts must add up to the balances, and when they do not the request is refused rather than
 * answered with numbers that do not fit together.
 */
@Service
@RequiredArgsConstructor
public class BalanceService {

    private final GroupRepository groups;
    private final ExpenseSplitRepository splits;
    private final SettlementRepository settlements;

    public GroupBalancesDto balances(UUID sub, UUID groupId) {
        List<BalanceRow> rows = groups.findBalances(sub, groupId);
        if (rows.isEmpty()) {
            throw Problems.groupNotFound();
        }
        long group = rows.get(0).groupId();
        Map<Long, UUID> members = new LinkedHashMap<>();
        Map<Long, Long> nets = new LinkedHashMap<>();
        for (BalanceRow row : rows) {
            if (row.personId() != null) {
                members.put(row.personId(), row.personPublicId());
                nets.put(row.personId(), row.netMinor());
            }
        }
        List<Edge> debts = new ArrayList<>(splits.findDebtEdges(sub, group));
        debts.addAll(settlements.findPaymentEdges(sub, group));
        if (!nonZero(nets).equals(nonZero(PairwiseDebts.balances(debts)))) {
            throw Problems.changedWhileReading();
        }

        List<MemberBalanceDto> balances = new ArrayList<>();
        nets.forEach((person, net) -> balances.add(new MemberBalanceDto(members.get(person), net)));
        return new GroupBalancesDto(rows.get(0).currency(), balances,
                transfers(DebtSimplifier.simplify(nets), members), transfers(PairwiseDebts.net(debts), members));
    }

    private static Map<Long, Long> nonZero(Map<Long, Long> nets) {
        Map<Long, Long> shown = new HashMap<>(nets);
        shown.values().removeIf(net -> net == 0);
        return shown;
    }

    /** A debt of a person who is not a member cannot be told apart from a change made while reading. */
    private static List<TransferDto> transfers(List<Transfer> transfers, Map<Long, UUID> members) {
        return transfers.stream()
                .map(transfer -> new TransferDto(member(members, transfer.from()), member(members, transfer.to()),
                        transfer.amountMinor()))
                .toList();
    }

    private static UUID member(Map<Long, UUID> members, long person) {
        UUID publicId = members.get(person);
        if (publicId == null) {
            throw Problems.changedWhileReading();
        }
        return publicId;
    }
}
