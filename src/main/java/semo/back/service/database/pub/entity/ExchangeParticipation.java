package semo.back.service.database.pub.entity;

import jakarta.persistence.*;
import lombok.*;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(
        name = "exchange_participation",
        uniqueConstraints = @UniqueConstraint(columnNames = {"exchange_id", "club_id"}))
@Getter
@Setter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class ExchangeParticipation extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "participation_id")
    private Long participationId;

    @Column(name = "exchange_id", nullable = false)
    private Long exchangeId;

    @Column(name = "club_id", nullable = false)
    private Long clubId;

    @Column(name = "direction", nullable = false, length = 20)
    private String direction;

    @Column(name = "status_code", nullable = false, length = 20)
    private String statusCode;

    @Column(name = "message", nullable = false, length = 1000)
    private String message;

    @Column(name = "reply", nullable = false, length = 1000)
    private String reply;

    @Column(name = "revision", nullable = false)
    private Long revision;
}
