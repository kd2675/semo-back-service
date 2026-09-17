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

    /**
     * 모임의 공유 테마를 변경하고 revision을 증가시킨다.
     *
     * 처리 규칙: 모임 생성 중이거나 기존 모임·외관 행에 대한 쓰기 잠금을 확보한 경로에서 호출한다.
     */
    public void apply(String themeKey) {
        this.themeKey = themeKey;
        this.revision++;
    }
}
