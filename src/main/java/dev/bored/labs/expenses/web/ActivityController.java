package dev.bored.labs.expenses.web;

import dev.bored.labs.common.security.Caller;
import dev.bored.labs.expenses.service.ActivityService;
import dev.bored.labs.expenses.web.ExpenseDtos.ActivityPage;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/expenses/activity")
@RequiredArgsConstructor
public class ActivityController {

    private final ActivityService activity;

    @GetMapping
    public ActivityPage list(@RequestParam(required = false) Integer limit, @RequestParam(required = false) String before) {
        return activity.list(Caller.current().sub(), before, limit);
    }
}
