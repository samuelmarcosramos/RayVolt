package com.rayvolt.backend.model;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import java.time.LocalDate;
import static org.assertj.core.api.Assertions.*;

@Tag("PT-9")
class UserAccountTest {
    private static final LocalDate END = LocalDate.parse("2026-11-25");

    @Test
    void emailIsStoredTrimmedAndLowercase() {
        UserAccount user = new UserAccount(" Ana ", "  Ana.Worker@Valdren.example ", "hash", Role.USER, null);
        assertThat(user.getEmail()).isEqualTo("ana.worker@valdren.example");
        assertThat(user.getName()).isEqualTo("Ana");
    }

    @Test
    void accountWithoutEndDateIsAlwaysActive() {
        UserAccount user = new UserAccount("Ana", "ana@valdren.example", "hash", Role.USER, null);
        assertThat(user.isActiveOn(LocalDate.MAX)).as("No end date never expires").isTrue();
    }

    @Test
    void accountIsActiveUpToAndIncludingItsEndDate() {
        UserAccount user = new UserAccount("Ana", "ana@valdren.example", "hash", Role.USER, END);
        assertThat(user.isActiveOn(END.minusDays(1))).as("Day before end date").isTrue();
        assertThat(user.isActiveOn(END)).as("On the end date").isTrue();
        assertThat(user.isActiveOn(END.plusDays(1))).as("Day after end date").isFalse();
    }

    @Test
    void missingRequiredFieldsAreRejected() {
        assertThatIllegalArgumentException().isThrownBy(() -> new UserAccount(" ", "a@b.c", "hash", Role.USER, null));
        assertThatIllegalArgumentException().isThrownBy(() -> new UserAccount("Ana", " ", "hash", Role.USER, null));
        assertThatIllegalArgumentException().isThrownBy(() -> new UserAccount("Ana", "a@b.c", "", Role.USER, null));
        assertThatIllegalArgumentException().isThrownBy(() -> new UserAccount("Ana", "a@b.c", "hash", null, null));
    }

    @Test
    @Tag("PT-10")
    void roleCanBeChangedButNotCleared() {
        UserAccount user = new UserAccount("Ana", "ana@valdren.example", "hash", Role.USER, null);
        user.changeRole(Role.TECHNICIAN);
        assertThat(user.getRole()).isEqualTo(Role.TECHNICIAN);
        assertThatIllegalArgumentException().isThrownBy(() -> user.changeRole(null));
        assertThat(user.getRole()).isEqualTo(Role.TECHNICIAN);
    }
}
