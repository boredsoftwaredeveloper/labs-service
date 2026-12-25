package dev.bored.labs.expenses.service;

import dev.bored.labs.expenses.domain.AppUser;
import dev.bored.labs.expenses.domain.ExpenseGroup;
import dev.bored.labs.expenses.domain.Settlement;
import dev.bored.common.exception.InvalidRequestException;
import dev.bored.labs.expenses.logic.Money;
import dev.bored.labs.expenses.repo.SettlementRepository;
import dev.bored.labs.expenses.web.Dtos;
import dev.bored.labs.expenses.web.Dtos.CreateSettlementRequest;
import dev.bored.labs.expenses.web.Dtos.SettlementDto;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SettlementService {

    private final SettlementRepository settlements;
    private final GroupService groups;

    public SettlementService(SettlementRepository settlements, GroupService groups) {
        this.settlements = settlements;
        this.groups = groups;
    }

    @Transactional(readOnly = true)
    public List<SettlementDto> list(AppUser me, long groupId) {
        ExpenseGroup group = groups.requireMember(groupId, me.getId());
        return settlements.findByExpenseGroupIdOrderBySettledOnDescIdDesc(groupId).stream()
                .map(s -> dto(s, group.getCurrency()))
                .toList();
    }

    /** Records a payment that already happened. No money moves through this service. */
    @Transactional
    public SettlementDto create(AppUser me, long groupId, CreateSettlementRequest req) {
        ExpenseGroup group = groups.requireMember(groupId, me.getId());
        Map<String, AppUser> members = groups.membersByEmail(group);
        AppUser from = groups.memberOrFail(members, req.fromEmail());
        AppUser to = groups.memberOrFail(members, req.toEmail());
        if (from.getId().equals(to.getId())) {
            throw new InvalidRequestException("Choose two different people.");
        }
        long minor = Money.toMinor(req.amount(), group.getCurrency());
        if (minor <= 0) {
            throw new InvalidRequestException("The amount must be greater than zero.");
        }
        Settlement saved = settlements.save(new Settlement(group, from, to, minor,
                req.date() != null ? req.date() : LocalDate.now(), me));
        return dto(saved, group.getCurrency());
    }

    private static SettlementDto dto(Settlement s, String currency) {
        return new SettlementDto(s.getId(), Dtos.user(s.getFromUser()), Dtos.user(s.getToUser()),
                Money.fromMinor(s.getAmountMinor(), currency), s.getSettledOn());
    }
}
