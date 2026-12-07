package za.co.sbsa.sbsa_fraud.repository;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import za.co.sbsa.sbsa_fraud.domain.Account;

/** Finds accounts by account number; an unknown number is rejected (FR-02). */
public interface AccountRepository extends JpaRepository<Account, Integer> {

    /**
     * Finds an account and locks its row until the current database transaction ends
     * ({@code SELECT ... FOR UPDATE}).
     * <p>
     * Fix for defect D-05: transactions for the same account are screened one after
     * another, so each velocity count sees every earlier transaction. Without the lock,
     * transactions arriving at the same moment could not see each other and a burst sent
     * in parallel was never flagged. Transactions for different accounts do not wait for
     * each other. Must be called inside a transaction.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Account> findByAccountNumber(String accountNumber);
}
