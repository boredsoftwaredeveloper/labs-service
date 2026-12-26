package dev.bored.labs.expenses.web;

import dev.bored.labs.expenses.service.GuestService;
import dev.bored.labs.expenses.web.GuestDtos.GuestComputeRequest;
import dev.bored.labs.expenses.web.GuestDtos.GuestComputeResponse;
import dev.bored.labs.expenses.web.GuestDtos.GuestSplitRequest;
import dev.bored.labs.expenses.web.GuestDtos.GuestSplitResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The two calculators that need no session. They know nothing of the caller and keep nothing. */
@RestController
@RequestMapping("/api/v1/expenses/guest")
@RequiredArgsConstructor
public class GuestController {

    private final GuestService guest;

    @PostMapping("/split")
    public GuestSplitResponse split(@Valid @RequestBody GuestSplitRequest request) {
        return guest.split(request);
    }

    @PostMapping("/compute")
    public GuestComputeResponse compute(@Valid @RequestBody GuestComputeRequest request) {
        return guest.compute(request);
    }
}
