package com.payments.iso.util;

import com.payments.iso.exception.PaymentValidationException;
import org.springframework.stereotype.Component;

import java.math.BigInteger;

/**
 * ISO 13616 IBAN structural and check-digit validator.
 *
 * <p>Algorithm:
 * <ol>
 *   <li>Move the first 4 characters to the end.
 *   <li>Replace each letter with two digits (A=10 … Z=35).
 *   <li>Compute mod 97; result must equal 1.
 * </ol>
 */
@Component
public class IbanValidator {

    private static final int IBAN_MIN_LENGTH = 15;
    private static final int IBAN_MAX_LENGTH = 34;

    public void validate(String iban) {
        if (iban == null || iban.isBlank()) {
            throw new PaymentValidationException("IBAN must not be blank");
        }

        String normalized = iban.replaceAll("\\s", "").toUpperCase();

        if (normalized.length() < IBAN_MIN_LENGTH || normalized.length() > IBAN_MAX_LENGTH) {
            throw new PaymentValidationException("IBAN length invalid: " + iban);
        }

        if (!normalized.matches("^[A-Z]{2}[0-9]{2}[A-Z0-9]+$")) {
            throw new PaymentValidationException("IBAN format invalid: " + iban);
        }

        // Rearrange: move first 4 chars to end
        String rearranged = normalized.substring(4) + normalized.substring(0, 4);

        // Convert letters to digits
        StringBuilder numeric = new StringBuilder();
        for (char c : rearranged.toCharArray()) {
            if (Character.isLetter(c)) {
                numeric.append(c - 'A' + 10);
            } else {
                numeric.append(c);
            }
        }

        // Mod 97 check
        BigInteger ibanNumber = new BigInteger(numeric.toString());
        if (ibanNumber.mod(BigInteger.valueOf(97)).intValue() != 1) {
            throw new PaymentValidationException("IBAN check digit invalid: " + iban);
        }
    }

    public boolean isValid(String iban) {
        try {
            validate(iban);
            return true;
        } catch (PaymentValidationException e) {
            return false;
        }
    }
}
