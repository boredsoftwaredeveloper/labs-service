package dev.bored.labs.expenses.service;

import dev.bored.labs.expenses.domain.AppUser;
import dev.bored.labs.expenses.domain.ExpenseGroup;
import dev.bored.labs.expenses.logic.Money;
import dev.bored.labs.expenses.logic.Transfer;
import dev.bored.labs.expenses.repo.GroupRepository;
import dev.bored.labs.expenses.web.Dtos;
import dev.bored.labs.expenses.web.Dtos.FriendBalanceDto;
import dev.bored.labs.expenses.web.Dtos.FriendDto;
import dev.bored.labs.expenses.web.Dtos.FriendGroupDto;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Everyone you share a group with, and the pairwise balance between you and each of them. */
@Service
public class FriendService {

    private final GroupRepository groups;
    private final BalanceService balances;

    public FriendService(GroupRepository groups, BalanceService balances) {
        this.groups = groups;
        this.balances = balances;
    }

    private static final class Acc {
        final AppUser user;
        final Map<String, Long> byCurrency = new LinkedHashMap<>();
        final List<FriendGroupDto> groups = new ArrayList<>();
        Acc(AppUser user) { this.user = user; }
    }

    @Transactional(readOnly = true)
    public List<FriendDto> list(AppUser me) {
        Map<Long, Acc> byUser = new LinkedHashMap<>();
        for (ExpenseGroup g : groups.findAllForUser(me.getId())) {
            // "Original" transfers are already netted between each pair of people, which is exactly "you and them".
            Map<Long, Long> vsMe = new LinkedHashMap<>();
            for (Transfer t : balances.compute(g).original()) {
                if (t.to() == me.getId()) vsMe.merge(t.from(), t.amountMinor(), Long::sum);
                else if (t.from() == me.getId()) vsMe.merge(t.to(), -t.amountMinor(), Long::sum);
            }
            for (AppUser member : g.getMembers()) {
                if (member.getId().equals(me.getId())) continue;
                long net = vsMe.getOrDefault(member.getId(), 0L);
                Acc acc = byUser.computeIfAbsent(member.getId(), id -> new Acc(member));
                acc.byCurrency.merge(g.getCurrency(), net, Long::sum);
                acc.groups.add(new FriendGroupDto(g.getId(), g.getName(), g.getCurrency(), Money.fromMinor(net, g.getCurrency())));
            }
        }
        return byUser.values().stream()
                .sorted(Comparator.comparing((Acc a) -> a.user, Dtos.BY_NAME))
                .map(a -> new FriendDto(Dtos.user(a.user),
                        a.byCurrency.entrySet().stream()
                                .map(e -> new FriendBalanceDto(e.getKey(), Money.fromMinor(e.getValue(), e.getKey()))).toList(),
                        a.groups))
                .toList();
    }
}
