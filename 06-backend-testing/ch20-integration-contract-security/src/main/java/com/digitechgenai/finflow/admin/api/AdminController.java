package com.digitechgenai.finflow.admin.api;

import java.time.Instant;
import java.util.UUID;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.digitechgenai.finflow.account.api.AccountResponse;
import com.digitechgenai.finflow.account.api.FreezeAccountRequest;
import com.digitechgenai.finflow.account.application.AccountAdministration;
import com.digitechgenai.finflow.audit.application.AuditPage;
import com.digitechgenai.finflow.audit.application.AuditQueries;
import com.digitechgenai.finflow.audit.application.AuditSearch;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

@RestController
@RequestMapping("/api/v1/admin")
public class AdminController {

    private final AccountAdministration administration;
    private final AuditQueries auditQueries;

    AdminController(AccountAdministration administration, AuditQueries auditQueries) {
        this.administration = administration;
        this.auditQueries = auditQueries;
    }

    @PostMapping("/accounts/{accountId}/freeze")
    public AccountResponse freeze(@PathVariable UUID accountId, @Valid @RequestBody FreezeAccountRequest request) {
        return AccountResponse.of(administration.freeze(accountId, request.reasonCode(), request.caseReference()));
    }

    @GetMapping("/audit-events")
    public AuditPage auditEvents(@RequestParam(required = false) String actor,
            @RequestParam(required = false) String targetId,
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to,
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "50") @Min(1) @Max(AuditQueries.MAX_PAGE_SIZE) int size) {
        return auditQueries.search(new AuditSearch(actor, targetId, from, to), cursor, size);
    }
}
