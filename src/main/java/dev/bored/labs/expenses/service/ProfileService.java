package dev.bored.labs.expenses.service;

import dev.bored.labs.expenses.domain.Person;
import dev.bored.labs.expenses.logic.Currencies;
import dev.bored.labs.expenses.repo.LedgerOwnerRepository;
import dev.bored.labs.expenses.repo.LedgerOwnerRepository.MeRow;
import dev.bored.labs.expenses.repo.PersonRepository;
import dev.bored.labs.expenses.web.Dtos.MeDto;
import dev.bored.labs.expenses.web.Dtos.MeUpdateRequest;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** The owner's ledger preferences: the label of their own person record and a default currency. */
@Service
@RequiredArgsConstructor
public class ProfileService {

    private final LedgerOwners ledger;
    private final LedgerOwnerRepository owners;
    private final PersonRepository people;

    /** The preferences; the first call creates the ledger and the owner's own record, labelled "You". */
    public MeDto me(UUID sub) {
        MeRow me = ledger.read(sub, () -> owners.findMe(sub));
        return new MeDto(me.selfPersonId(), me.label(), me.defaultCurrency());
    }

    /** Replaces the label and the default currency; the last write wins. */
    public MeDto update(UUID sub, MeUpdateRequest request) {
        String currency = Currencies.require(request.defaultCurrency());
        return ledger.write(sub, owner -> {
            Person self = people.findByOwnerSubAndSelfTrue(sub).orElseThrow();
            self.rename(request.label());
            owner.setDefaultCurrency(currency);
            return new MeDto(self.getPublicId(), self.getName(), owner.getDefaultCurrency());
        });
    }
}
