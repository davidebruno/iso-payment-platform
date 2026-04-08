package com.payments.iso.service;

import com.payments.iso.exception.PaymentValidationException;
import com.payments.iso.util.IbanValidator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.*;

@DisplayName("IbanValidator Unit Tests")
class IbanValidatorTest {

    private IbanValidator validator;

    @BeforeEach
    void setUp() { validator = new IbanValidator(); }

    @ParameterizedTest(name = "Valid IBAN: {0}")
    @ValueSource(strings = {
        "DE89370400440532013000",
        "GB29NWBK60161331926819",
        "FR7630006000011234567890189",
        "NL91ABNA0417164300",
        "ES9121000418450200051332"
    })
    void shouldPassValidIbans(String iban) {
        assertThatNoException().isThrownBy(() -> validator.validate(iban));
        assertThat(validator.isValid(iban)).isTrue();
    }

    @ParameterizedTest(name = "Invalid IBAN: {0}")
    @ValueSource(strings = {
        "DE00370400440532013000",   // bad check digits
        "XX89370400440532013000",   // unknown country
        "DE8937",                   // too short
        "",                         // blank
        "NOT-AN-IBAN"
    })
    void shouldRejectInvalidIbans(String iban) {
        assertThat(validator.isValid(iban)).isFalse();
    }

    @Test
    void shouldThrowOnNullIban() {
        assertThatThrownBy(() -> validator.validate(null))
                .isInstanceOf(PaymentValidationException.class)
                .hasMessageContaining("blank");
    }

    @Test
    void shouldStripSpacesBeforeValidating() {
        // IBAN with spaces — common in paper/UI representations
        assertThatNoException().isThrownBy(() ->
                validator.validate("DE89 3704 0044 0532 0130 00"));
    }
}
