package com.digitechgenai.finflow.transfer.api;

import java.util.UUID;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Request body for {@code POST /api/v1/transfers}.
 *
 * <p>{@code amount} is a JSON <strong>string</strong> ("250.00"), not a number, so that no
 * client or proxy ever parses money into a binary floating-point value.
 */
public record CreateTransferRequest(
        @NotNull
        UUID sourceAccountId,

        @NotNull
        UUID destinationAccountId,

        @NotBlank
        @Pattern(regexp = "\\d{1,15}(\\.\\d{1,4})?", message = "must be a plain decimal such as 250.00")
        @DecimalMin(value = "0.01", message = "must be at least 0.01")
        String amount,

        @NotBlank
        @Pattern(regexp = "[A-Z]{3}", message = "must be a three-letter ISO 4217 code")
        String currency,

        @Size(max = 140)
        String reference) {
}
