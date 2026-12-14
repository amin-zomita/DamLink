package com.damlink.donor.config;

import com.damlink.donor.domain.BloodGroup;
import com.damlink.donor.domain.Donor;
import com.damlink.donor.service.DonorService;
import com.damlink.donor.support.DonorTestSupport;
import com.damlink.donor.support.ServiceIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.support.PropertiesLoaderUtils;
import org.springframework.test.context.TestPropertySource;

import java.time.Instant;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/** Les durées viennent de la configuration (valeurs différentes des défauts, base dédiée à ce contexte). */
@ServiceIntegrationTest
@TestPropertySource(properties = {
        "damlink.donor.min-days-between-donations=90",
        "damlink.donor.rejected-bag-deferral-days=30",
        "spring.datasource.url=jdbc:h2:mem:donor-test-properties;MODE=MySQL;DB_CLOSE_DELAY=-1"
})
class DonorPropertiesTest extends DonorTestSupport {

    @Autowired
    private DonorService donorService;

    @Test
    void configuredMinDelay_isUsed() {
        Donor donor = donorRepository.save(newDonor("donor1"));

        donorService.recordDonation(donor.getId(), BloodGroup.O_NEG, Instant.now());

        LocalDate expected = reload(donor).getLastDonationDate().plusDays(90);
        assertThat(reload(donor).getNextEligibleDate()).isEqualTo(expected);
        assertThat(onlySnapshot("donor.eligibility.changed").nextEligibleDate()).isEqualTo(expected);
    }

    @Test
    void configuredDeferralDays_areUsed() {
        Donor donor = donorRepository.save(newDonor("donor1"));

        donorService.deferAfterRejectedBag(donor.getId(), "DL-2026-001000", "motif", Instant.now());

        assertThat(deferralRepository.findByDonorId(donor.getId())).singleElement()
                .satisfies(d -> assertThat(d.getEndDate()).isEqualTo(d.getStartDate().plusDays(29)));
    }

    // Fichier servi par le Config Server
    @Test
    void configRepoFile_containsContractValues() throws Exception {
        var properties = PropertiesLoaderUtils.loadProperties(
                new FileSystemResource("../../config-repo/donor-service.properties"));

        assertThat(properties).containsKeys("damlink.donor.min-days-between-donations",
                "damlink.donor.rejected-bag-deferral-days");
        DonorProperties bound = new Binder(new MapConfigurationPropertySource(properties))
                .bind("damlink.donor", DonorProperties.class).get();
        assertThat(bound).isEqualTo(new DonorProperties(56, 180));
    }
}
