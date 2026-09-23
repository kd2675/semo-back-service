package semo.back.service.database.pub.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import semo.back.service.common.jpa.CommonDateEntity;

@org.hibernate.annotations.Immutable
@Entity
@Table(
        name = "document_version",
        uniqueConstraints =
                @UniqueConstraint(
                        name = "uk_document_version_number",
                        columnNames = {"document_id", "version_number"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class DocumentVersion extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "document_version_id")
    private Long documentVersionId;

    @Column(name = "document_id", nullable = false, updatable = false)
    private Long documentId;

    @Column(name = "club_id", nullable = false, updatable = false)
    private Long clubId;

    @Column(name = "version_number", nullable = false, updatable = false)
    private int versionNumber;

    @Column(name = "title", nullable = false, length = 200, updatable = false)
    private String title;

    @Column(name = "content", nullable = false, columnDefinition = "TEXT", updatable = false)
    private String content;

    @Column(name = "reference_url", length = 1000, updatable = false)
    private String referenceUrl;

    @Column(name = "published_by_club_profile_id", nullable = false, updatable = false)
    private Long publishedByClubProfileId;
}
