package semo.back.service.database.pub.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import semo.back.service.common.jpa.CommonDateEntity;

/** Club-wide visual preference. Never stores permissions, menu presets or arbitrary CSS. */
@Entity
@Table(name = "club_appearance")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ClubAppearance extends CommonDateEntity {
    @Id
    @Column(name = "club_id")
    private Long clubId;

    @Column(name = "theme_key", nullable = false, length = 60)
    private String themeKey;

    @Column(name = "revision", nullable = false)
    private long revision;

    public ClubAppearance(Long clubId) {
        this.clubId = clubId;
        this.themeKey = "base-semo";
    }

    /** Used inside club creation, or while the existing club and appearance rows are write-locked. */
    public void apply(String themeKey) {
        this.themeKey = themeKey;
        this.revision++;
    }
}
