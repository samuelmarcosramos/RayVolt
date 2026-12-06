package com.rayvolt.backend.model;

import com.rayvolt.backend.errors.BadRequestException;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import static org.assertj.core.api.Assertions.*;

@Tag("PT-37")
class DamageReportTest {

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", " ", "   ", "\t\n"})
    void descriptionIsRequired(String description) {
        assertThatThrownBy(() -> new DamageReport(description))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("Describe the damage to report it");
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 499, 500})
    void descriptionUpToTheLimitIsAccepted(int length) {
        assertThat(new DamageReport("x".repeat(length)).description()).hasSize(length);
    }

    @Test
    void descriptionJustOverTheLimitIsRejected() {
        assertThatThrownBy(() -> new DamageReport("x".repeat(501)))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("Damage description must have at most 500 characters");
    }

    @Test
    void limitIsFiveHundredCharacters() {
        assertThat(DamageReport.MAX_DESCRIPTION_LENGTH).isEqualTo(500);
    }

    @Test
    void surroundingSpacesAreStrippedAndNotCounted() {
        DamageReport report = new DamageReport("  " + "x".repeat(500) + " \n");
        assertThat(report.description()).isEqualTo("x".repeat(500));
    }

    @Test
    void innerTextIsKeptAsWritten() {
        assertThat(new DamageReport(" Front brake  does not work ").description())
                .isEqualTo("Front brake  does not work");
    }
}
