package semo.back.service.database.pub.entity;

import java.time.LocalDate;
import java.time.LocalDateTime;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.Immutable;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(
        name = "qualification_type",
        uniqueConstraints =
                @UniqueConstraint(
                        name = "uk_qualification_type_title",
                        columnNames = {"club_id", "title"}))
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class QualificationType extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "qualification_type_id")
    private Long qualificationTypeId;

    @Column(name = "club_id", nullable = false)
    private Long clubId;

    @Column(name = "title", nullable = false, length = 120)
    private String title;

    @Column(name = "description", nullable = false, length = 2000)
    private String description;

    @Column(name = "accepting_applications", nullable = false)
    private boolean acceptingApplications;

    @Column(name = "row_version", nullable = false)
    private int version;

    @Column(name = "current_revision_number", nullable = false)
    private int currentRevisionNumber;

    public void update(String title, String description, boolean accepting, int revision) {
        this.title = title;
        this.description = description;
        acceptingApplications = accepting;
        currentRevisionNumber = revision;
    }

    public void incrementVersion() {
        version++;
    }
}
