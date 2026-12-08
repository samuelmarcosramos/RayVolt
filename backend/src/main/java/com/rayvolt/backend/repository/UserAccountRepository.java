package com.rayvolt.backend.repository;

import com.rayvolt.backend.model.Role;
import com.rayvolt.backend.model.UserAccount;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;

public interface UserAccountRepository extends JpaRepository<UserAccount, Long> {
    Optional<UserAccount> findByEmail(String email);

    boolean existsByEmail(String email);

    List<UserAccount> findAllByOrderByNameAscIdAsc();

    List<UserAccount> findByRoleOrderByNameAscIdAsc(Role role);

    long countByRole(Role role);

    /** Locks every admin row, so two demotions cannot both pass the last-admin check. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT u FROM UserAccount u WHERE u.role = com.rayvolt.backend.model.Role.ADMIN")
    List<UserAccount> lockAdmins();
}
