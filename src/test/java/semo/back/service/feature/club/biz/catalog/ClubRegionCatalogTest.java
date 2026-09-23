package semo.back.service.feature.club.biz.catalog;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import semo.back.service.common.exception.SemoException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ClubRegionCatalogTest {
    private final ClubRegionCatalog catalog = new ClubRegionCatalog(new ObjectMapper());

    @Test
    void resolve_newDistrict_acceptsOfficialCode() {
        assertThat(catalog.resolve("OFFLINE", "28", "28125", null, null).regionLabel())
                .isEqualTo("인천광역시 제물포구");
    }

    @Test
    void resolve_missingProvince_rejectsLocalClub() {
        assertThatThrownBy(() -> catalog.resolve("OFFLINE", null, null, null, null))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void resolve_districtInAnotherProvince_rejectsInvalidPair() {
        assertThatThrownBy(() -> catalog.resolve("OFFLINE", "26", "11110", null, null))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void resolve_retiredDistrict_rejectsNewSelection() {
        assertThatThrownBy(() -> catalog.resolve("OFFLINE", "28", "28110", null, null))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void resolveStored_retiredDistrict_preservesSavedLocation() {
        assertThat(catalog.resolveStored("OFFLINE", "28", "28110", null, null).regionLabel())
                .isEqualTo("인천광역시 중구");
    }

    @Test
    void resolveStored_retiredProvince_preservesSavedLocation() {
        assertThat(catalog.resolveStored("OFFLINE", "29", "29110", null, null).regionLabel())
                .isEqualTo("광주광역시 동구");
    }

    @Test
    void resolveStored_sejong_doesNotRepeatName() {
        assertThat(catalog.resolveStored("OFFLINE", "36", "36110", null, null).regionLabel())
                .isEqualTo("세종특별자치시");
    }
}
