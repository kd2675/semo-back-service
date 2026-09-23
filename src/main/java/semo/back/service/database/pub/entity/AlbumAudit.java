package semo.back.service.database.pub.entity;

import jakarta.persistence.*;
import lombok.*;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(name = "album_audit")
@Getter
@Setter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class AlbumAudit extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "audit_id")
    private Long auditId;

    @Column(name = "club_id", nullable = false)
    private Long clubId;

    @Column(name = "album_id", nullable = false)
    private Long albumId;

    @Column(name = "photo_id", nullable = true)
    private Long photoId;

    @Column(name = "actor_profile_id", nullable = false)
    private Long actorProfileId;

    @Column(name = "actor_name", nullable = false, length = 100)
    private String actorName;

    @Column(name = "action_code", nullable = false, length = 40)
    private String actionCode;

    @Column(name = "detail", nullable = false, length = 1000)
    private String detail;
}
