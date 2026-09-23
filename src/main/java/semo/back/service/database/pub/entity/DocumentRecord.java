package semo.back.service.database.pub.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(name = "document_record")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class DocumentRecord extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "document_id")
    private Long documentId;

    @Column(name = "club_id", nullable = false)
    private Long clubId;

    @Column(name = "status_code", nullable = false, length = 20)
    private String statusCode;

    @Column(name = "draft_title", nullable = false, length = 200)
    private String draftTitle;

    @Column(name = "draft_content", nullable = false, columnDefinition = "TEXT")
    private String draftContent;

    @Column(name = "draft_reference_url", length = 1000)
    private String draftReferenceUrl;

    @Column(name = "published_title", length = 200)
    private String publishedTitle;

    @Column(name = "published_version", nullable = false)
    private int publishedVersion;

    @Column(name = "draft_pending", nullable = false)
    private boolean draftPending;

    @Column(name = "created_by_club_profile_id", nullable = false)
    private Long createdByClubProfileId;

    @Column(name = "updated_by_club_profile_id", nullable = false)
    private Long updatedByClubProfileId;

    @Version
    @Column(name = "revision", nullable = false)
    private Long revision;

    public void editDraft(String title, String content, String referenceUrl, Long actor) {
        draftTitle = title;
        draftContent = content;
        draftReferenceUrl = referenceUrl;
        draftPending = true;
        updatedByClubProfileId = actor;
    }

    public void publish(Long actor) {
        publishedVersion++;
        publishedTitle = draftTitle;
        draftPending = false;
        statusCode = "PUBLISHED";
        updatedByClubProfileId = actor;
    }

    public void archive(Long actor) {
        statusCode = "ARCHIVED";
        updatedByClubProfileId = actor;
    }
}
