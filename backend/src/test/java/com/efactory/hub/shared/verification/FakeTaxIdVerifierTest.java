package com.efactory.hub.shared.verification;

import com.efactory.hub.shared.verification.TaxIdVerifier.Status;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class FakeTaxIdVerifierTest {

    private final FakeTaxIdVerifier verifier = new FakeTaxIdVerifier();

    @ParameterizedTest
    @ValueSource(strings = {"27AAPFU0939F1ZV", "29AAGCB7383J1Z4", "27AAACE1234F1Z6"})
    void acceptsGstinsWithTheRightCheckCharacter(String gstin) {
        assertThat(TaxIdFormats.isValidGstin(gstin)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"27AAPFU0939F1ZX", "27AAPFU0939F1Z", "27aapfu0939f1zv", "AB12345678901ZZ", ""})
    void rejectsMalformedGstins(String gstin) {
        assertThat(TaxIdFormats.isValidGstin(gstin)).isFalse();
    }

    @Test
    void activeGstinAndItsPanShareTheLegalName() {
        var gstin = verifier.verifyGstin(" 27aaace1234f1z6 ");
        var pan = verifier.verifyPan("AAACE1234F");

        assertThat(gstin.status()).isEqualTo(Status.ACTIVE);
        assertThat(gstin.taxId()).isEqualTo("27AAACE1234F1Z6");
        assertThat(pan.status()).isEqualTo(Status.ACTIVE);
        assertThat(gstin.legalName()).isEqualTo(pan.legalName()).isEqualTo("TEST COMPANY AAACE1234F");
    }

    @Test
    void testNumbersGiveNotFoundAndInactive() {
        assertThat(verifier.verifyGstin("27AAACE0000F1ZK").status()).isEqualTo(Status.NOT_FOUND);
        assertThat(verifier.verifyGstin("27AAACE9999F1Z2").status()).isEqualTo(Status.INACTIVE);
        assertThat(verifier.verifyPan("AAACE0000F").status()).isEqualTo(Status.NOT_FOUND);
        assertThat(verifier.verifyPan("AAACE9999F").status()).isEqualTo(Status.INACTIVE);
    }

    @Test
    void badFormatIsNotLookedUp() {
        assertThat(verifier.verifyPan("AAAAA123").status()).isEqualTo(Status.INVALID_FORMAT);
        assertThat(verifier.verifyGstin(null).status()).isEqualTo(Status.INVALID_FORMAT);
    }
}
