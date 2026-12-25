package dev.bored.labs.expenses.service;

import dev.bored.labs.expenses.logic.Cursor;
import dev.bored.labs.expenses.repo.GroupRepository;
import dev.bored.labs.expenses.web.Dtos.CurrencyTotal;
import dev.bored.labs.expenses.web.Dtos.GroupSummaryDto;
import dev.bored.labs.expenses.web.Dtos.MeDto;
import dev.bored.labs.expenses.web.Dtos.OverviewDto;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;

/** The home screen in two reads: the owner's profile, and every group with the owner's balance in it. */
@Service
@RequiredArgsConstructor
public class OverviewService {

    private final ProfileService profile;
    private final GroupRepository groups;

    public OverviewDto overview(UUID sub) {
        MeDto me = profile.me(sub);
        List<GroupSummaryDto> summaries = groups.findPage(sub, Cursor.FIRST_PAGE, Limit.of(Cursor.MAX_LIMIT)).stream()
                .map(GroupService::summary).toList();
        return new OverviewDto(me, summaries, totals(summaries));
    }

    /**
     * The owner's position per currency of their groups: what the owner is owed in the groups where it is positive,
     * and what the owner owes, as a positive number, in the groups where it is negative.
     */
    private static List<CurrencyTotal> totals(List<GroupSummaryDto> groups) {
        Map<String, long[]> byCurrency = new TreeMap<>();
        for (GroupSummaryDto group : groups) {
            long[] total = byCurrency.computeIfAbsent(group.currency(), currency -> new long[2]);
            if (group.myBalanceMinor() > 0) {
                total[0] += group.myBalanceMinor();
            } else {
                total[1] -= group.myBalanceMinor();
            }
        }
        return byCurrency.entrySet().stream()
                .map(entry -> new CurrencyTotal(entry.getKey(), entry.getValue()[0], entry.getValue()[1]))
                .toList();
    }
}
