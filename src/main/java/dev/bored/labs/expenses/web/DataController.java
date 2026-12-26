package dev.bored.labs.expenses.web;

import dev.bored.labs.common.security.Caller;
import dev.bored.labs.expenses.service.LedgerDataService;
import dev.bored.labs.expenses.web.DataDtos.ImportResult;
import dev.bored.labs.expenses.web.DataDtos.LedgerExport;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/expenses")
@RequiredArgsConstructor
public class DataController {

    private final LedgerDataService data;

    @GetMapping("/export")
    public LedgerExport export() {
        return data.export(Caller.current().sub());
    }

    @PostMapping("/import")
    @ResponseStatus(HttpStatus.CREATED)
    public ImportResult importLedger(@Valid @RequestBody LedgerExport document) {
        return data.importLedger(Caller.current().sub(), document);
    }

    @DeleteMapping("/data")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteAll() {
        data.deleteAll(Caller.current().sub());
    }
}
