package semo.back.service.database.pub.entity;

import jakarta.persistence.*;
import lombok.*;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(
        name = "market_application",
        uniqueConstraints = @UniqueConstraint(columnNames = {"item_id", "applicant_profile_id"}))
@Getter
@Setter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class MarketApplication extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "application_id")
    private Long applicationId;

    @Column(name = "club_id", nullable = false)
    private Long clubId;

    @Column(name = "item_id", nullable = false)
    private Long itemId;

    @Column(name = "applicant_profile_id", nullable = false)
    private Long applicantProfileId;

    @Column(name = "request_key", nullable = false, length = 36)
    private String requestKey;

    @Column(name = "message", nullable = false, length = 1000)
    private String message;

    @Column(name = "contact_hint", nullable = false, length = 200)
    private String contactHint;

    @Column(name = "status_code", nullable = false, length = 24)
    private String status;

    @Column(name = "accepted_version", nullable = false)
    private Long acceptedVersion;

    @Column(name = "reservation_note", nullable = false, length = 1000)
    private String reservationNote;

    @Column(name = "revision", nullable = false)
    private Long revision;
}
