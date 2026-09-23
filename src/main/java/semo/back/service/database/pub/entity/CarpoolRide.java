package semo.back.service.database.pub.entity;

import java.time.LocalDateTime;

import jakarta.persistence.*;
import lombok.*;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(name = "carpool_ride")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class CarpoolRide extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "carpool_ride_id")
    private Long carpoolRideId;

    @Column(name = "club_id", nullable = false)
    private Long clubId;

    @Column(name = "driver_club_profile_id", nullable = false)
    private Long driverClubProfileId;

    @Column(name = "driver_name", nullable = false, length = 100)
    private String driverName;

    @Column(name = "title", nullable = false, length = 120)
    private String title;

    @Column(name = "origin_area", nullable = false, length = 120)
    private String originArea;

    @Column(name = "destination_area", nullable = false, length = 120)
    private String destinationArea;

    @Column(name = "instructions", nullable = false, length = 1000)
    private String instructions;

    @Column(name = "meeting_details", nullable = false, length = 2000)
    private String meetingDetails;

    @Column(name = "departs_at", nullable = false)
    private LocalDateTime departsAt;

    @Column(name = "arrives_at", nullable = false)
    private LocalDateTime arrivesAt;

    @Column(name = "passenger_seats", nullable = false)
    private int passengerSeats;

    @Column(name = "status_code", nullable = false, length = 20)
    private String statusCode;

    @Column(name = "row_version", nullable = false)
    private int version;

    public void update(
            String title,
            String origin,
            String destination,
            String instructions,
            String meeting,
            LocalDateTime departure,
            LocalDateTime arrival,
            int seats) {
        this.title = title;
        this.originArea = origin;
        this.destinationArea = destination;
        this.instructions = instructions;
        this.meetingDetails = meeting;
        this.departsAt = departure;
        this.arrivesAt = arrival;
        this.passengerSeats = seats;

        if (carpoolRideId != null) {
            version++;
        }
    }

    public void advanceVersion() {
        version++;
    }

    public void close(String status) {
        this.statusCode = status;
    }
}
