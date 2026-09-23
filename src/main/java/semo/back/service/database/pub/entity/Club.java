package semo.back.service.database.pub.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(name = "club")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class Club extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "club_id")
    private Long clubId;

    @Column(name = "name", nullable = false, length = 120)
    private String name;

    @Column(name = "summary", length = 255)
    private String summary;

    @Column(name = "description", length = 2000)
    private String description;

    @Column(name = "target_audience", length = 300)
    private String targetAudience;

    @Column(name = "meeting_schedule", length = 200)
    private String meetingSchedule;

    @Column(name = "fee_guide", length = 300)
    private String feeGuide;

    @Column(name = "category_key", length = 40)
    private String categoryKey;

    @Column(name = "activity_category", length = 30)
    private String activityCategory;

    @Column(name = "affiliation_type", length = 30)
    private String affiliationType;

    @Column(name = "visibility_status", nullable = false, length = 20)
    private String visibilityStatus;

    @Column(name = "membership_policy", nullable = false, length = 20)
    private String membershipPolicy;

    @Column(name = "region_scope", nullable = false, length = 20)
    private String regionScope;

    @Column(name = "region_depth1_code", length = 10)
    private String regionDepth1Code;

    @Column(name = "region_depth2_code", length = 10)
    private String regionDepth2Code;

    @Column(name = "region_depth1_name", length = 60)
    private String regionDepth1Name;

    @Column(name = "region_depth2_name", length = 60)
    private String regionDepth2Name;

    @Column(name = "region_label", nullable = false, length = 140)
    private String regionLabel;

    @Column(name = "image_file_name", length = 255)
    private String imageFileName;

    @Column(name = "active", nullable = false)
    private boolean active;

    public void close() {
        this.active = false;
    }
}
