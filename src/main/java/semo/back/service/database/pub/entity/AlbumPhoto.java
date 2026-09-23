package semo.back.service.database.pub.entity;

import jakarta.persistence.*;
import lombok.*;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(name = "album_photo")
@Getter
@Setter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class AlbumPhoto extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "photo_id")
    private Long photoId;

    @Column(name = "club_id", nullable = false)
    private Long clubId;

    @Column(name = "album_id", nullable = false)
    private Long albumId;

    @Column(name = "owner_profile_id", nullable = false)
    private Long ownerProfileId;

    @Column(name = "created_by_profile_id", nullable = false)
    private Long createdByProfileId;

    @Column(name = "owner_name", nullable = false, length = 100)
    private String ownerName;

    @Column(name = "request_key", nullable = false, length = 36)
    private String requestKey;

    @Column(name = "caption", nullable = false, length = 1000)
    private String caption;

    @Column(name = "status_code", nullable = false, length = 20)
    private String statusCode;

    @Column(name = "source_notice_id", nullable = true)
    private Long sourceNoticeId;

    @Column(name = "source_file_name", nullable = true, length = 255)
    private String sourceFileName;

    @Column(name = "deletion_requested", nullable = false)
    private boolean deletionRequested;

    @Column(name = "review_reason", nullable = false, length = 1000)
    private String reviewReason;

    @Column(name = "revision", nullable = false)
    private Long revision;
}
