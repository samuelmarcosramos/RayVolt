package com.rayvolt.backend.service;

import com.rayvolt.backend.errors.ConflictException;
import com.rayvolt.backend.model.*;
import com.rayvolt.backend.repository.DepositAccountRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import static org.assertj.core.api.Assertions.*;

@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:sandbox-account")
@Transactional
@Tag("PT-55")
class SandboxAccountIT {
    @Autowired UserService users;
    @Autowired DepositAccountRepository accounts;
    @Autowired DepositService deposits;

    @ParameterizedTest
    @EnumSource(value = RiderCategory.class, names = {"CONTRACTOR", "VISITOR"})
    void createdRiderCanHoldWithoutManualSandboxSetupAndIsNeverAutomaticallyRefilled(RiderCategory category) {
        UserAccount user = create(category);
        assertThat(balance(user)).isEqualByComparingTo("40.00");
        DepositHold hold = deposits.hold(user.getId(), new BigDecimal("20.00"));
        assertThat(hold.getAmount()).isEqualByComparingTo("20.00");
        assertThat(balance(user)).isEqualByComparingTo("20.00");
        // A second hold consumes the remaining credit, it never funds the account again.
        deposits.hold(user.getId(), new BigDecimal("20.00"));
        assertThat(balance(user)).isEqualByComparingTo("0.00");
        assertThatThrownBy(() -> deposits.hold(user.getId(), new BigDecimal("0.01")))
                .isInstanceOf(ConflictException.class).hasMessageContaining("insufficient sandbox balance");
    }

    @ParameterizedTest
    @EnumSource(value = RiderCategory.class, names = {"WORKER", "SECURITY_GUARD"})
    void exemptRidersDoNotGetSandboxAccounts(RiderCategory category) {
        assertThat(accounts.findById(create(category).getId())).isEmpty();
    }

    private UserAccount create(RiderCategory category) {
        return users.create("Sandbox rider", "sandbox-" + category + "@valdren.example", "Initial-pass",
                Role.USER, category.requiresDeposit() ? LocalDate.of(2099, 12, 31) : null, category);
    }

    private BigDecimal balance(UserAccount user) {
        return accounts.findById(user.getId()).orElseThrow().getAvailableBalance();
    }
}
