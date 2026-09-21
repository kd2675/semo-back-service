package semo.back.service.database.pub.entity;

import jakarta.persistence.*;
import lombok.*;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(name = "schedule_vote_reminder")
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class ScheduleVoteReminder extends CommonDateEntity {
    @Id
    @Column(name = "vote_id", nullable = false)
    private Long voteId;

    @Column(name = "enabled", nullable = false)
    private boolean enabled;

    @Column(name = "minutes_before", nullable = false)
    private Integer minutesBefore;

    @Column(name = "revision", nullable = false)
    private Long revision;

    @Column(name = "dispatch_deadline", nullable = true)
    private java.time.LocalDateTime dispatchDeadline;

    @Column(name = "after_profile_id", nullable = false)
    private Long afterProfileId;

    @Column(name = "completed_at", nullable = true)
    private java.time.LocalDateTime completedAt;

    public void configure(boolean enabled, int minutes) {
        this.enabled = enabled;
        minutesBefore = minutes;
        revision++;
    }

    public void begin(java.time.LocalDateTime deadline) {
        dispatchDeadline = deadline;
        afterProfileId = 0L;
        completedAt = null;
    }

    public void advance(Long id) {
        afterProfileId = id;
    }

    public void complete(java.time.LocalDateTime now) {
        completedAt = now;
    }
}
