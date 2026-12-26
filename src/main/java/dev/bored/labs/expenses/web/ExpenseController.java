package dev.bored.labs.expenses.web;

import dev.bored.labs.common.security.Caller;
import dev.bored.labs.expenses.service.ExpenseService;
import dev.bored.labs.expenses.web.ExpenseDtos.ExpenseDto;
import dev.bored.labs.expenses.web.ExpenseDtos.ExpensePage;
import dev.bored.labs.expenses.web.ExpenseDtos.ExpenseRequest;
import dev.bored.labs.expenses.web.ExpenseDtos.ExpenseUpdateRequest;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/expenses/groups/{groupId}/expenses")
@RequiredArgsConstructor
public class ExpenseController {

    private final ExpenseService expenses;

    @GetMapping
    public ExpensePage list(@PathVariable UUID groupId, @RequestParam(required = false) Integer limit,
                            @RequestParam(required = false) String before) {
        return expenses.list(Caller.current().sub(), groupId, before, limit);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ExpenseDto create(@PathVariable UUID groupId, @Valid @RequestBody ExpenseRequest request) {
        return expenses.create(Caller.current().sub(), groupId, request);
    }

    @PutMapping("/{expenseId}")
    public ExpenseDto update(@PathVariable UUID groupId, @PathVariable UUID expenseId,
                             @Valid @RequestBody ExpenseUpdateRequest request) {
        return expenses.update(Caller.current().sub(), groupId, expenseId, request);
    }

    @DeleteMapping("/{expenseId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID groupId, @PathVariable UUID expenseId) {
        expenses.delete(Caller.current().sub(), groupId, expenseId);
    }
}
