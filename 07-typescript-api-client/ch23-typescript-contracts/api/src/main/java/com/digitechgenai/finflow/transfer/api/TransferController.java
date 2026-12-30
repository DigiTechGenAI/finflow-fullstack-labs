package com.digitechgenai.finflow.transfer.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import java.net.URI;
import java.util.UUID;

import jakarta.validation.Valid;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import com.digitechgenai.finflow.shared.money.Money;
import com.digitechgenai.finflow.shared.web.CallerContext;
import com.digitechgenai.finflow.transfer.application.TransferCommand;
import com.digitechgenai.finflow.transfer.application.TransferResult;
import com.digitechgenai.finflow.transfer.application.TransferService;
import com.digitechgenai.finflow.transfer.domain.IdempotencyKey;

@RestController
@RequestMapping("/api/v1/transfers")
public class TransferController {

    static final String IDEMPOTENCY_KEY = "Idempotency-Key";
    /** FinFlow convention (not a standard header): tells clients the response is a replay. */
    static final String IDEMPOTENT_REPLAYED = "Idempotent-Replayed";

    private final TransferService transferService;
    private final CallerContext callerContext;

    public TransferController(TransferService transferService, CallerContext callerContext) {
        this.transferService = transferService;
        this.callerContext = callerContext;
    }

    @Operation(operationId = "createTransfer", summary = "Move money between two accounts, exactly once per Idempotency-Key")
    @ApiResponse(responseCode = "201", description = "Created, or the first result again for a repeated key",
            headers = {
                @Header(name = "Location", description = "The new transfer's URL", schema = @Schema(type = "string")),
                @Header(name = IDEMPOTENT_REPLAYED, description = "true if this is the stored result of an earlier request",
                        schema = @Schema(type = "string", allowableValues = { "true", "false" })) },
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = TransferResponse.class)))
    @PostMapping
    public ResponseEntity<TransferResponse> createTransfer(
            @Parameter(description = "Created once per transfer (a UUID); the same key on every retry of it")
            @RequestHeader(IDEMPOTENCY_KEY) String idempotencyKey,
            @Valid @RequestBody CreateTransferRequest request) {

        TransferCommand command = new TransferCommand(
                callerContext.currentCustomerId(),
                IdempotencyKey.of(idempotencyKey),
                request.sourceAccountId(),
                request.destinationAccountId(),
                Money.of(request.amount(), request.currency()),
                request.reference());

        TransferResult result = transferService.createTransfer(command);

        URI location = ServletUriComponentsBuilder.fromCurrentRequestUri()
                .path("/{id}")
                .buildAndExpand(result.transfer().id())
                .toUri();

        return ResponseEntity.created(location)
                .header(IDEMPOTENT_REPLAYED, Boolean.toString(result.replayed()))
                .body(TransferResponse.from(result.transfer()));
    }

    @Operation(operationId = "getTransfer", summary = "One of the caller's transfers")
    @GetMapping("/{transferId}")
    public TransferResponse getTransfer(@PathVariable UUID transferId) {
        return TransferResponse.from(transferService.getTransfer(transferId, callerContext.currentCustomerId()));
    }
}
