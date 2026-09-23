package semo.back.service.database.pub.entity;

import jakarta.persistence.*;
import lombok.*;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(name = "activity_album")
@Getter
@Setter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class ActivityAlbum extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "album_id")
    private Long albumId;

    @Column(name = "club_id", nullable = false)
    private Long clubId;

    @Column(name = "request_key", nullable = false, length = 36)
    private String requestKey;

    @Column(name = "title", nullable = false, length = 160)
    private String title;

    @Column(name = "description", nullable = false, length = 5000)
    private String description;

    @Column(name = "activity_date", nullable = true)
    private java.time.LocalDate activityDate;

    @Column(name = "source_notice_id", nullable = true)
    private Long sourceNoticeId;

    @Column(name = "status_code", nullable = false, length = 20)
    private String statusCode;

    @Column(name = "cover_photo_id", nullable = true)
    private Long coverPhotoId;

    @Column(name = "revision", nullable = false)
    private Long revision;
}
