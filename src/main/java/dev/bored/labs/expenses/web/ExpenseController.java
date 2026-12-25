package dev.bored.labs.expenses.web;

import dev.bored.labs.expenses.security.CurrentUserService;
import dev.bored.labs.expenses.service.ExpenseService;
import dev.bored.labs.expenses.web.Dtos.CreateExpenseRequest;
import dev.bored.labs.expenses.web.Dtos.ExpenseDto;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/expenses/groups/{groupId}/expenses")
public class ExpenseController {

    private final ExpenseService expenses;
    private final CurrentUserService currentUser;

    public ExpenseController(ExpenseService expenses, CurrentUserService currentUser) {
        this.expenses = expenses;
        this.currentUser = currentUser;
    }

    @GetMapping
    public List<ExpenseDto> list(@PathVariable long groupId) {
        return expenses.list(currentUser.require(), groupId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ExpenseDto create(@PathVariable long groupId, @Valid @RequestBody CreateExpenseRequest request) {
        return expenses.create(currentUser.require(), groupId, request);
    }

    @PutMapping("/{expenseId}")
    public ExpenseDto update(@PathVariable long groupId, @PathVariable long expenseId, @Valid @RequestBody CreateExpenseRequest request) {
        return expenses.update(currentUser.require(), groupId, expenseId, request);
    }

    @DeleteMapping("/{expenseId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable long groupId, @PathVariable long expenseId) {
        expenses.delete(currentUser.require(), groupId, expenseId);
    }
}
