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

@Entity
@Table(
        name = "profile_notification_preference",
        uniqueConstraints = @UniqueConstraint(columnNames = {"profile_id", "scope_club_id"}))
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class ProfileNotificationPreference extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long profileNotificationPreferenceId;

    @Column(nullable = false)
    private Long profileId;

    /** Zero is the account-wide setting; positive values are club IDs. */
    @Column(nullable = false)
    private Long scopeClubId;

    @Column(nullable = false)
    private boolean enabled;

    public void changeEnabled(boolean enabled) {
        this.enabled = enabled;
    }
}
