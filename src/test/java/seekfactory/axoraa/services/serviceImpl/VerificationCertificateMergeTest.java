package seekfactory.axoraa.services.serviceImpl;

import org.junit.jupiter.api.Test;
import seekfactory.axoraa.dto.common.FactoryCertificate;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Certificate copies sent with the verification form join the profile's certificates. */
class VerificationCertificateMergeTest {
    private static FactoryCertificate cert(String id, String title) {
        return FactoryCertificate.builder().id(id).title(title).imageUrl("/api/v1/media/a.pdf").custom(true).build();
    }

    @Test
    void addsNewOnesFirstAndReplacesTheSameTitle() {
        List<FactoryCertificate> merged = FactoryServiceImpl.mergeCertificates(
                List.of(cert("old-iso", "ISO 9001"), cert("ce", "CE Certification")),
                List.of(cert("new-iso", "iso 9001 "), cert("rohs", "RoHS Compliance")));
        assertThat(merged).extracting(FactoryCertificate::getId).containsExactly("new-iso", "rohs", "ce");
    }

    @Test
    void worksWithoutExistingCertificates() {
        assertThat(FactoryServiceImpl.mergeCertificates(null, List.of(cert("a", "ISO 14001"))))
                .extracting(FactoryCertificate::getId).containsExactly("a");
    }
}
