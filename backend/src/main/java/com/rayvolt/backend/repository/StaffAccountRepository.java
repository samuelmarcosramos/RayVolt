package com.rayvolt.backend.repository;

import com.rayvolt.backend.model.StaffAccount;
import com.rayvolt.backend.model.StaffAccountRole;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StaffAccountRepository extends JpaRepository<StaffAccount, Long> {
    List<StaffAccount> findByRoleOrderByDisplayName(StaffAccountRole role);

    Optional<StaffAccount> findByIdAndRole(Long id, StaffAccountRole role);
}
