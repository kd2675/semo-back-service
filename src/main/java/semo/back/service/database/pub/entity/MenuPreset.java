package semo.back.service.database.pub.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import semo.back.service.common.jpa.CommonDateEntity;

/** Account-owned menu selection; never contains club records, memberships or grants. */
@Entity
@Table(
        name = "menu_preset",
        uniqueConstraints =
                @UniqueConstraint(
                        name = "uk_menu_preset_profile_name",
                        columnNames = {"profile_id", "name"}))
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class MenuPreset extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "menu_preset_id")
    private Long menuPresetId;

    @Column(name = "profile_id", nullable = false)
    private Long profileId;

    @Column(name = "name", nullable = false, length = 40)
    private String name;

    // Only validated [A-Z0-9_]+ keys, in display order. Commas cannot occur in keys.
    @Column(name = "feature_keys", nullable = false, length = 4096)
    private String featureKeys;
}
