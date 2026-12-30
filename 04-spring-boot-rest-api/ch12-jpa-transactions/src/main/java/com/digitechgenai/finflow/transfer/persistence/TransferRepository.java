package com.digitechgenai.finflow.transfer.persistence;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.digitechgenai.finflow.transfer.domain.Transfer;

public interface TransferRepository extends JpaRepository<Transfer, UUID> {
}
