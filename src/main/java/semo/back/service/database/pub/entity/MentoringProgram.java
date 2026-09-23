package semo.back.service.database.pub.entity;

import jakarta.persistence.*;
import lombok.*;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(name = "mentoring_program")
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class MentoringProgram extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "mentoring_program_id")
    private Long mentoringProgramId;

    @Column(name = "club_id", nullable = false)
    private Long clubId;

    @Column(name = "title", nullable = false, length = 120)
    private String title;

    @Column(name = "description", nullable = false, length = 2000)
    private String description;

    @Column(name = "pair_capacity", nullable = false)
    private int pairCapacity;

    @Column(name = "mentor_capacity", nullable = false)
    private int mentorCapacity;

    @Column(name = "status_code", nullable = false, length = 20)
    private String statusCode;

    @Column(name = "row_version", nullable = false)
    private int version;

    public void update(String title, String description, int pairCapacity, int mentorCapacity) {
        this.title = title;
        this.description = description;
        this.pairCapacity = pairCapacity;
        this.mentorCapacity = mentorCapacity;

        if (mentoringProgramId != null) {
            advanceVersion();
        }
    }

    public void advanceVersion() {
        version++;
    }

    public void close() {
        statusCode = "CLOSED";
    }
}
