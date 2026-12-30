package com.finedge.auth.domain;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface UserRepository extends JpaRepository<User, UUID> {

    /** Spring Data writes the SQL from the method name. */
    Optional<User> findByEmail(String email);

    /** SELECT ... FOR UPDATE: two requests about the same user are handled one after the other. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.id = :id")
    Optional<User> findForUpdate(UUID id);

    boolean existsByEmail(String email);

    /**
     * One atomic UPDATE, so parallel wrong guesses cannot overwrite each other's count.
     * Reaching the limit starts a lock and resets the counter for after the lock ends.
     */
    @Modifying
    @Query("""
            update User u set
              u.lockedUntil = case when u.failedLoginAttempts + 1 >= :limit then :lockUntil else u.lockedUntil end,
              u.failedLoginAttempts = case when u.failedLoginAttempts + 1 >= :limit then 0
                                      else u.failedLoginAttempts + 1 end
            where u.id = :id""")
    void recordFailedLogin(UUID id, int limit, Instant lockUntil);

    @Modifying
    @Query("update User u set u.failedLoginAttempts = 0, u.lockedUntil = null where u.id = :id")
    void clearFailedLogins(UUID id);
}
