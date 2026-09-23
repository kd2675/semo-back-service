package semo.back.service.database.pub.entity;

import java.time.LocalDate;
import java.time.LocalDateTime;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.Immutable;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(
        name = "qualification_criterion",
        uniqueConstraints =
                @UniqueConstraint(
                        name = "uk_qualification_criterion_revision",
                        columnNames = {"qualification_type_id", "revision_number"}))
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Immutable
public class QualificationCriterion extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "qualification_criterion_id")
    private Long qualificationCriterionId;

    @Column(name = "club_id", nullable = false)
    private Long clubId;

    @Column(name = "qualification_type_id", nullable = false)
    private Long qualificationTypeId;

    @Column(name = "revision_number", nullable = false)
    private int revisionNumber;

    @Column(name = "title", nullable = false, length = 120)
    private String title;

    @Column(name = "description", nullable = false, length = 2000)
    private String description;

    @Column(name = "criteria_text", nullable = false, length = 4000)
    private String criteriaText;

    @Column(name = "validity_days", nullable = true)
    private Integer validityDays;

    @Column(name = "actor_club_profile_id", nullable = false)
    private Long actorClubProfileId;

    @Column(name = "actor_name", nullable = false, length = 100)
    private String actorName;
}
