package semo.back.service.database.pub.entity;

import jakarta.persistence.*;
import lombok.*;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(
        name = "wheel_record",
        uniqueConstraints =
                @UniqueConstraint(
                        name = "uk_wheel_record_request",
                        columnNames = {"club_id", "request_key"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class WheelRecord extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "wheel_id")
    private Long wheelId;

    @Column(name = "club_id", nullable = false)
    private Long clubId;

    @Column(name = "title", nullable = false, length = 100)
    private String title;

    @Column(name = "description", nullable = false, length = 2000)
    private String description;

    @Column(name = "candidates_json", nullable = false, columnDefinition = "text")
    private String candidatesJson;

    @Column(name = "status_code", nullable = false, length = 12)
    private String statusCode;

    @Column(name = "revision", nullable = false)
    private Long revision;

    @Column(name = "spin_count", nullable = false)
    private Long spinCount;

    @Column(name = "created_by_profile_id", nullable = false)
    private Long createdByProfileId;

    @Column(name = "request_key", nullable = false, length = 36)
    private String requestKey;

    @Column(name = "request_hash", nullable = false, length = 64)
    private String requestHash;

    public void edit(String title, String description, String candidatesJson) {
        this.title = title;
        this.description = description;
        this.candidatesJson = candidatesJson;
        revision++;
    }

    public void transition(String status) {
        statusCode = status;
        revision++;
    }

    public long nextSpin() {
        return ++spinCount;
    }
}
