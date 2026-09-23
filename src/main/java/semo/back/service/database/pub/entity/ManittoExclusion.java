package semo.back.service.database.pub.entity;

import jakarta.persistence.*;
import lombok.*;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(
        name = "manitto_exclusion",
        uniqueConstraints = {
            @UniqueConstraint(
                    name = "uk_manitto_exclusion_0",
                    columnNames = {"manitto_id", "first_profile_id", "second_profile_id"})
        })
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class ManittoExclusion extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "exclusion_id", nullable = false)
    private Long exclusionId;

    @Column(name = "manitto_id", nullable = false)
    private Long manittoId;

    @Column(name = "first_profile_id", nullable = false)
    private Long firstProfileId;

    @Column(name = "second_profile_id", nullable = false)
    private Long secondProfileId;
}
