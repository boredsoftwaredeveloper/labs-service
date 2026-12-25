package dev.bored.labs.expenses.web;

import dev.bored.labs.expenses.security.CurrentUserService;
import dev.bored.labs.expenses.service.ActivityService;
import dev.bored.labs.expenses.web.Dtos.ActivityDto;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/expenses/activity")
public class ActivityController {

    private final ActivityService activity;
    private final CurrentUserService currentUser;

    public ActivityController(ActivityService activity, CurrentUserService currentUser) {
        this.activity = activity;
        this.currentUser = currentUser;
    }

    /** Newest first. {@code limit} defaults to 50 and is capped at 200. */
    @GetMapping
    public List<ActivityDto> recent(@RequestParam(required = false) Integer limit) {
        return activity.recent(currentUser.require(), limit);
    }
}
