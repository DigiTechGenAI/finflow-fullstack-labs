package com.digitechgenai.finflow.transfer.persistence;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.digitechgenai.finflow.transfer.domain.Transfer;

public interface TransferRepository extends JpaRepository<Transfer, UUID> {

    Optional<Transfer> findByInitiatedByAndIdempotencyKey(UUID initiatedBy, String idempotencyKey);

    Optional<Transfer> findByIdAndInitiatedBy(UUID id, UUID initiatedBy);
}
