package semo.back.service.database.pub.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import semo.back.service.database.pub.entity.MenuPreset;

public interface MenuPresetRepository extends JpaRepository<MenuPreset, Long> {
    List<MenuPreset> findByProfileIdOrderByMenuPresetIdDesc(Long profileId);

    Optional<MenuPreset> findByMenuPresetIdAndProfileId(Long menuPresetId, Long profileId);

    boolean existsByProfileIdAndNameIgnoreCase(Long profileId, String name);

    long countByProfileId(Long profileId);
}
