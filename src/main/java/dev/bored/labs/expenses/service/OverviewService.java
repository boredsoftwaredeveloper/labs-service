package dev.bored.labs.expenses.service;

import dev.bored.labs.expenses.logic.Cursor;
import dev.bored.labs.expenses.logic.Totals;
import dev.bored.labs.expenses.logic.Totals.Position;
import dev.bored.labs.expenses.repo.GroupRepository;
import dev.bored.labs.expenses.web.Dtos.CurrencyTotal;
import dev.bored.labs.expenses.web.Dtos.GroupSummaryDto;
import dev.bored.labs.expenses.web.Dtos.MeDto;
import dev.bored.labs.expenses.web.Dtos.OverviewDto;
import java.util.List;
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
        List<Position> positions = summaries.stream()
                .map(group -> new Position(group.currency(), group.myBalanceMinor())).toList();
        return new OverviewDto(me, summaries, Totals.of(positions, CurrencyTotal::new));
    }
}
