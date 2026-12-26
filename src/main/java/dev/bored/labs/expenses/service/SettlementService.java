package dev.bored.labs.expenses.service;

import dev.bored.labs.expenses.domain.ExpenseGroup;
import dev.bored.labs.expenses.domain.Settlement;
import dev.bored.labs.expenses.limits.Limits;
import dev.bored.labs.expenses.logic.Cursor;
import dev.bored.labs.expenses.logic.Dates;
import dev.bored.labs.expenses.repo.GroupRepository;
import dev.bored.labs.expenses.repo.LedgerOwnerRepository;
import dev.bored.labs.expenses.repo.SettlementRepository;
import dev.bored.labs.expenses.repo.SettlementRepository.SettlementRow;
import dev.bored.labs.expenses.service.Participants.Context;
import dev.bored.labs.expenses.web.ExpenseDtos.SettlementDto;
import dev.bored.labs.expenses.web.ExpenseDtos.SettlementPage;
import dev.bored.labs.expenses.web.ExpenseDtos.SettlementRequest;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;

/**
 * The payments between two members of a group. A payment cannot be edited: a wrong one is deleted and a new one
 * recorded. Like everything else it is only ever found through the owner, so another account's id is answered like an
 * unknown one. Amounts are never logged.
 */
@Service
@RequiredArgsConstructor
public class SettlementService {

    private final LedgerOwners ledger;
    private final LedgerOwnerRepository owners;
    private final GroupRepository groups;
    private final Participants participants;
    private final SettlementRepository settlements;
    private final Limits limits;

    /** A page of the group's payments, newest first. */
    public SettlementPage list(UUID sub, UUID groupId, String before, Integer limit) {
        Cursor.Dated position = Cursor.decodeDated(before);
        int size = Cursor.pageSize(limit);
        ExpenseGroup group = groups.findByOwnerSubAndPublicId(sub, groupId).orElseThrow(Problems::groupNotFound);
        List<SettlementRow> rows = settlements.findPage(sub, group.getId(), position.day(), position.created(),
                position.id(), Limit.of(size + 1));
        Cursor.Page<SettlementDto> page = Cursor.pageBy(rows, size,
                row -> Cursor.encode(row.date(), row.createdAt(), row.id()),
                row -> new SettlementDto(row.publicId(), row.from(), row.to(), row.amountMinor(), row.date()));
        return new SettlementPage(page.items(), page.nextBefore());
    }

    /** Records that one member paid another. */
    public SettlementDto create(UUID sub, UUID groupId, SettlementRequest request) {
        LocalDate date = Dates.parse(request.date());
        if (request.fromPersonId().equals(request.toPersonId())) {
            throw Problems.paymentToSelf();
        }
        return ledger.write(sub, owner -> {
            Context context = participants.context(sub, groupId);
            participants.requireMembers(sub, context, List.of(request.fromPersonId(), request.toPersonId()));
            if (owners.countExpensesAndSettlements(sub, context.groupId()).accountSettlements() >= limits.settlementsPerOwner()) {
                throw Problems.settlementsLimit(limits.settlementsPerOwner());
            }
            Settlement settlement = settlements.save(new Settlement(sub, context.groupId(),
                    context.members().get(request.fromPersonId()), context.members().get(request.toPersonId()),
                    request.amountMinor(), date));
            return new SettlementDto(settlement.getPublicId(), request.fromPersonId(), request.toPersonId(),
                    settlement.getAmountMinor(), settlement.getSettledOn());
        });
    }

    public void delete(UUID sub, UUID groupId, UUID settlementId) {
        ledger.run(sub, owner -> settlements.delete(
                settlements.findInGroup(sub, groupId, settlementId).orElseThrow(Problems::settlementNotFound)));
    }
}
