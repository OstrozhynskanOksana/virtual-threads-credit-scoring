package ua.kpi.comsys.vthreads;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CreditRequestValidatorTest {

    private static CreditRequest request(String taxId, String amount, int term) {
        return new CreditRequest(taxId, amount == null ? null : new BigDecimal(amount), term);
    }

    @Test
    void acceptsValidRequestIncludingBoundaries() {
        assertDoesNotThrow(() -> CreditRequestValidator.validate(request("1234567890", "50000.00", 24)));
        assertDoesNotThrow(() -> CreditRequestValidator.validate(request("0000000000", "1000.00", 1)));
        assertDoesNotThrow(() -> CreditRequestValidator.validate(request("9999999999", "1000000.00", 120)));
    }

    @Test
    void rejectsNullRequest() {
        assertThrows(IllegalArgumentException.class, () -> CreditRequestValidator.validate(null));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "123456789", "12345678901", "12345abcde", " 123456789"})
    void rejectsInvalidTaxId(String taxId) {
        assertThrows(IllegalArgumentException.class,
                () -> CreditRequestValidator.validate(request(taxId, "5000.00", 12)));
    }

    @Test
    void rejectsNullTaxId() {
        assertThrows(IllegalArgumentException.class,
                () -> CreditRequestValidator.validate(request(null, "5000.00", 12)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"999.99", "0", "-100.00", "1000000.01"})
    void rejectsAmountOutOfRange(String amount) {
        assertThrows(IllegalArgumentException.class,
                () -> CreditRequestValidator.validate(request("1234567890", amount, 12)));
    }

    @Test
    void rejectsNullAmount() {
        assertThrows(IllegalArgumentException.class,
                () -> CreditRequestValidator.validate(request("1234567890", null, 12)));
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -1, 121})
    void rejectsTermOutOfRange(int term) {
        assertThrows(IllegalArgumentException.class,
                () -> CreditRequestValidator.validate(request("1234567890", "5000.00", term)));
    }
}
