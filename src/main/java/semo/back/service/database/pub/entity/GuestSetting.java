package semo.back.service.database.pub.entity;

import jakarta.persistence.*;

import lombok.*;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(name = "guest_setting")
@Getter
@Setter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class GuestSetting extends CommonDateEntity {
    @Id
    @Column(name = "club_id", nullable = false)
    private Long clubId;

    @Column(name = "max_visits", nullable = false)
    private Integer maxVisits;

    @Column(name = "member_invites", nullable = false)
    private boolean memberInvites;

    @Column(name = "revision", nullable = false)
    private Long revision;
}
