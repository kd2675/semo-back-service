package semo.back.service.database.pub.entity;

import java.time.LocalDateTime;

import jakarta.persistence.*;
import lombok.*;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(
        name = "club_exchange",
        uniqueConstraints = @UniqueConstraint(columnNames = {"club_id", "request_key"}))
@Getter
@Setter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class ClubExchange extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "exchange_id")
    private Long exchangeId;

    @Column(name = "club_id", nullable = false)
    private Long clubId;

    @Column(name = "request_key", nullable = false, length = 36)
    private String requestKey;

    @Column(name = "title", nullable = false, length = 160)
    private String title;

    @Column(name = "description", nullable = false, length = 2000)
    private String description;

    @Column(name = "location_label", nullable = false, length = 200)
    private String location;

    @Column(name = "starts_at", nullable = false)
    private LocalDateTime startsAt;

    @Column(name = "ends_at", nullable = false)
    private LocalDateTime endsAt;

    @Column(name = "status_code", nullable = false, length = 20)
    private String statusCode;

    @Column(name = "cancel_reason", nullable = false, length = 1000)
    private String cancelReason;

    @Column(name = "revision", nullable = false)
    private Long revision;
}
