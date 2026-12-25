package dev.bored.labs.expenses.web;

import dev.bored.labs.expenses.security.CurrentUserService;
import dev.bored.labs.expenses.service.SettlementService;
import dev.bored.labs.expenses.web.Dtos.CreateSettlementRequest;
import dev.bored.labs.expenses.web.Dtos.SettlementDto;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/expenses/groups/{groupId}/settlements")
public class SettlementController {

    private final SettlementService settlements;
    private final CurrentUserService currentUser;

    public SettlementController(SettlementService settlements, CurrentUserService currentUser) {
        this.settlements = settlements;
        this.currentUser = currentUser;
    }

    @GetMapping
    public List<SettlementDto> list(@PathVariable long groupId) {
        return settlements.list(currentUser.require(), groupId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public SettlementDto create(@PathVariable long groupId, @Valid @RequestBody CreateSettlementRequest request) {
        return settlements.create(currentUser.require(), groupId, request);
    }
}
