package dev.bored.labs.expenses.web;

import dev.bored.labs.common.security.Caller;
import dev.bored.labs.expenses.service.OverviewService;
import dev.bored.labs.expenses.web.Dtos.OverviewDto;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/expenses/overview")
@RequiredArgsConstructor
public class OverviewController {

    private final OverviewService overview;

    @GetMapping
    public OverviewDto get() {
        return overview.overview(Caller.current().sub());
    }
}
