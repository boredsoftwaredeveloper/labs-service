package dev.bored.labs.expenses.web;

import dev.bored.labs.common.security.Caller;
import dev.bored.labs.expenses.service.SettlementService;
import dev.bored.labs.expenses.web.ExpenseDtos.SettlementDto;
import dev.bored.labs.expenses.web.ExpenseDtos.SettlementPage;
import dev.bored.labs.expenses.web.ExpenseDtos.SettlementRequest;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/expenses/groups/{groupId}/settlements")
@RequiredArgsConstructor
public class SettlementController {

    private final SettlementService settlements;

    @GetMapping
    public SettlementPage list(@PathVariable UUID groupId, @RequestParam(required = false) Integer limit,
                               @RequestParam(required = false) String before) {
        return settlements.list(Caller.current().sub(), groupId, before, limit);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public SettlementDto create(@PathVariable UUID groupId, @Valid @RequestBody SettlementRequest request) {
        return settlements.create(Caller.current().sub(), groupId, request);
    }

    @DeleteMapping("/{settlementId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID groupId, @PathVariable UUID settlementId) {
        settlements.delete(Caller.current().sub(), groupId, settlementId);
    }
}
