package semo.back.service.database.pub.entity;

import jakarta.persistence.*;
import lombok.*;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(
        name = "personal_scrap",
        uniqueConstraints = {
            @UniqueConstraint(
                    name = "uk_scrap_source",
                    columnNames = {"profile_id", "club_id", "kind", "resource_id"}),
            @UniqueConstraint(
                    name = "uk_scrap_request",
                    columnNames = {"profile_id", "request_key"})
        })
@Getter
@Setter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class PersonalScrap extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "scrap_id")
    private Long scrapId;

    @Column(name = "profile_id", nullable = false)
    private Long profileId;

    @Column(name = "folder_id")
    private Long folderId;

    @Column(name = "club_id")
    private Long clubId;

    @Column(name = "kind", nullable = false, length = 50)
    private String kind;

    @Column(name = "resource_id")
    private Long resourceId;

    @Column(name = "title", nullable = false, length = 200)
    private String title;

    @Column(name = "address", nullable = false, length = 500)
    private String address;

    @Column(name = "url", nullable = false, length = 2000)
    private String url;

    @Column(name = "note", nullable = false, length = 3000)
    private String note;

    @Column(name = "request_key", nullable = false, length = 36)
    private String requestKey;

    @Column(name = "revision", nullable = false)
    private long revision;
}
