package dev.bored.labs.expenses.service;

import dev.bored.labs.expenses.domain.AppUser;
import dev.bored.labs.expenses.domain.ExpenseGroup;
import dev.bored.labs.expenses.logic.DebtSimplifier;
import dev.bored.labs.expenses.logic.PairwiseDebts;
import dev.bored.labs.expenses.logic.PairwiseDebts.Edge;
import dev.bored.labs.expenses.logic.Transfer;
import dev.bored.labs.expenses.repo.ExpenseRepository;
import dev.bored.labs.expenses.repo.PairAmount;
import dev.bored.labs.expenses.repo.SettlementRepository;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Turns the ledger (expenses and payments) into balances and payment suggestions.
 * Balances are always derived, never stored, so they can't drift out of sync with the expenses.
 */
@Service
public class BalanceService {

    public record Result(Map<Long, Long> net, List<Transfer> simplified, List<Transfer> original) {}

    private final ExpenseRepository expenses;
    private final SettlementRepository settlements;

    public BalanceService(ExpenseRepository expenses, SettlementRepository settlements) {
        this.expenses = expenses;
        this.settlements = settlements;
    }

    /** Net balance per member in minor units. Positive: is owed money. Negative: owes money. */
    @Transactional(readOnly = true)
    public Map<Long, Long> netBalances(ExpenseGroup group) {
        return net(group, edges(group));
    }

    @Transactional(readOnly = true)
    public Result compute(ExpenseGroup group) {
        List<Edge> edges = edges(group);
        Map<Long, Long> net = net(group, edges);
        return new Result(net, DebtSimplifier.simplify(net), PairwiseDebts.net(edges));
    }

    private List<Edge> edges(ExpenseGroup group) {
        List<Edge> edges = new ArrayList<>();
        for (PairAmount p : expenses.owedByPair(group.getId())) {
            edges.add(new Edge(p.debtor(), p.creditor(), p.amount()));
        }
        // A payment from A to B reduces what A owes B, so it is a negative debt.
        for (PairAmount p : settlements.paidByPair(group.getId())) {
            edges.add(new Edge(p.debtor(), p.creditor(), -p.amount()));
        }
        return edges;
    }

    private Map<Long, Long> net(ExpenseGroup group, List<Edge> edges) {
        Map<Long, Long> net = new LinkedHashMap<>();
        for (AppUser member : group.getMembers()) {
            net.put(member.getId(), 0L); // members with no activity still appear, at zero
        }
        PairwiseDebts.balances(edges).forEach((id, value) -> net.merge(id, value, Long::sum));
        return net;
    }
}
