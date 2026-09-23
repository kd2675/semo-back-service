package semo.back.service.database.pub.entity;

import java.time.LocalDateTime;

import jakarta.persistence.*;
import lombok.*;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(name = "duty_shift")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class DutyShift extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "duty_shift_id")
    private Long dutyShiftId;

    @Column(name = "club_id", nullable = false)
    private Long clubId;

    @Column(name = "title", nullable = false, length = 120)
    private String title;

    @Column(name = "location", nullable = false, length = 200)
    private String location;

    @Column(name = "instructions", nullable = false, length = 1000)
    private String instructions;

    @Column(name = "starts_at", nullable = false)
    private LocalDateTime startsAt;

    @Column(name = "ends_at", nullable = false)
    private LocalDateTime endsAt;

    @Column(name = "capacity", nullable = false)
    private int capacity;

    @Column(name = "status_code", nullable = false, length = 20)
    private String statusCode;

    @Column(name = "row_version", nullable = false)
    private int version;

    public void update(
            String title,
            String location,
            String instructions,
            LocalDateTime startsAt,
            LocalDateTime endsAt,
            int capacity) {
        this.title = title;
        this.location = location;
        this.instructions = instructions;
        this.startsAt = startsAt;
        this.endsAt = endsAt;
        this.capacity = capacity;

        if (dutyShiftId != null) {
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
