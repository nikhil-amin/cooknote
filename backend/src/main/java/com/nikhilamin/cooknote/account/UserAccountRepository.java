package com.nikhilamin.cooknote.account;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface UserAccountRepository extends JpaRepository<UserAccount, UUID> {

    /** Written as lower() = lower() so PostgreSQL uses the user_account_username_lower_uq index. */
    @Query("select u from UserAccount u where lower(u.username) = lower(:username)")
    Optional<UserAccount> findByUsernameIgnoreCase(String username);

    @Query("select count(u) > 0 from UserAccount u where lower(u.username) = lower(:username)")
    boolean existsByUsernameIgnoreCase(String username);

    /** True when an account other than {@code id} holds the name in any case (FR-008). */
    @Query("select count(u) > 0 from UserAccount u where lower(u.username) = lower(:username) and u.id <> :id")
    boolean existsByUsernameIgnoreCaseAndIdNot(String username, UUID id);

    boolean existsByRole(String role);

    /** SELECT … FOR UPDATE: serializes password change and deletion (data-model.md Concurrency). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from UserAccount u where u.id = :id")
    Optional<UserAccount> findByIdForUpdate(UUID id);
}
