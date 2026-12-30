package com.digitechgenai.finflow.transfer.api;

import io.swagger.v3.oas.annotations.Operation;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.digitechgenai.finflow.transfer.application.TransferPolicyProperties;

@RestController
@RequestMapping("/api/v1/transfer-policy")
class TransferPolicyController {

    private final TransferPolicyProperties policy;

    TransferPolicyController(TransferPolicyProperties policy) {
        this.policy = policy;
    }

    @Operation(operationId = "getTransferPolicy", summary = "Limits for a single transfer, per currency")
    @GetMapping
    TransferPolicyResponse currentPolicy() {
        return TransferPolicyResponse.from(policy);
    }
}
