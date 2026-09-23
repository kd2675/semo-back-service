package semo.back.service.database.pub.entity;

import jakarta.persistence.*;
import lombok.*;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(
        name = "personal_scrap_folder",
        uniqueConstraints = {
            @UniqueConstraint(
                    name = "uk_scrap_folder_name",
                    columnNames = {"profile_id", "name"})
        })
@Getter
@Setter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class PersonalScrapFolder extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "folder_id")
    private Long folderId;

    @Column(name = "profile_id", nullable = false)
    private Long profileId;

    @Column(name = "name", nullable = false, length = 40)
    private String name;

    @Column(name = "revision", nullable = false)
    private long revision;
}
