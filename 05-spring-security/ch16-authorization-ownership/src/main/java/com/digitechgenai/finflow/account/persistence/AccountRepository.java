package com.digitechgenai.finflow.account.persistence;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.digitechgenai.finflow.account.domain.Account;

public interface AccountRepository extends JpaRepository<Account, UUID> {

    boolean existsByIdAndCustomerId(UUID id, UUID customerId);

    List<Account> findByCustomerIdOrderByAccountNumber(UUID customerId);

    /**
     * Locks the given accounts for update, always in ascending ID order.
     * A consistent lock order is what prevents A->B and B->A transfers from deadlocking.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Account a where a.id in :ids order by a.id")
    List<Account> lockAllByIdOrdered(@Param("ids") Collection<UUID> ids);
}
