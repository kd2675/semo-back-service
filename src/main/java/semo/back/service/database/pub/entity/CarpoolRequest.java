package semo.back.service.database.pub.entity;

import java.time.LocalDateTime;

import jakarta.persistence.*;
import lombok.*;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(name = "carpool_request")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class CarpoolRequest extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "carpool_request_id")
    private Long carpoolRequestId;

    @Column(name = "club_id", nullable = false)
    private Long clubId;

    @Column(name = "carpool_ride_id", nullable = false)
    private Long carpoolRideId;

    @Column(name = "rider_club_profile_id", nullable = false)
    private Long riderClubProfileId;

    @Column(name = "rider_name", nullable = false, length = 100)
    private String riderName;

    @Column(name = "note", nullable = false, length = 1000)
    private String note;

    @Column(name = "status_code", nullable = false, length = 20)
    private String statusCode;

    public void close(String status) {
        this.statusCode = status;
    }
}
