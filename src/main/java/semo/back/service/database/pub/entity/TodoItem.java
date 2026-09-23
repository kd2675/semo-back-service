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

import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(
        name = "todo_item",
        uniqueConstraints =
                @jakarta.persistence.UniqueConstraint(
                        name = "uk_todo_item_recurrence_source",
                        columnNames = "recurrence_source_todo_item_id"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class TodoItem extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "todo_item_id")
    private Long todoItemId;

    @Column(name = "club_id", nullable = false)
    private Long clubId;

    @Column(name = "created_by_club_profile_id", nullable = false)
    private Long createdByClubProfileId;

    @Column(name = "responsible_position_id")
    private Long responsiblePositionId;

    @Column(name = "responsible_position_name", length = 100)
    private String responsiblePositionName;

    public void assignToPosition(Long positionId, String name) {
        responsiblePositionId = positionId;
        responsiblePositionName = name;
        assignedClubProfileId = null;
        assignedByClubProfileId = null;
        assignmentMode = "DIRECT_ASSIGN";
    }

    @Column(name = "assigned_club_profile_id")
    private Long assignedClubProfileId;

    @Column(name = "assigned_by_club_profile_id")
    private Long assignedByClubProfileId;

    @Column(name = "todo_type", nullable = false, length = 30)
    private String todoType;

    @Column(name = "assignment_mode", nullable = false, length = 30)
    private String assignmentMode;

    @Column(name = "status_code", nullable = false, length = 20)
    private String statusCode;

    @Builder.Default
    @Column(name = "priority_code", nullable = false, length = 20)
    private String priorityCode = "NORMAL";

    @Builder.Default
    @Column(name = "recruitment_capacity", nullable = false)
    private Integer recruitmentCapacity = 1;

    @Column(name = "title", nullable = false, length = 150)
    private String title;

    @Column(name = "description", length = 2000)
    private String description;

    @Column(name = "due_at")
    private LocalDateTime dueAt;

    @Column(name = "work_start_at")
    private LocalDateTime workStartAt;

    @Column(name = "work_end_at")
    private LocalDateTime workEndAt;

    @Column(name = "linked_schedule_event_id")
    private Long linkedScheduleEventId;

    @Column(name = "linked_decision_record_id")
    private Long linkedDecisionRecordId;

    @Builder.Default
    @Column(name = "recurrence_frequency", nullable = false, length = 20)
    private String recurrenceFrequency = "NONE";

    @Builder.Default
    @Column(name = "recurrence_interval", nullable = false)
    private Integer recurrenceInterval = 1;

    @Builder.Default
    @Column(name = "recurrence_mode", nullable = false, length = 24)
    private String recurrenceMode = "AFTER_COMPLETION";

    @Column(name = "recurrence_anchor_day")
    private Integer recurrenceAnchorDay;

    @Column(name = "next_occurrence_at")
    private LocalDateTime nextOccurrenceAt;

    public void anchorRecurrence(Integer day) {
        recurrenceAnchorDay = day;
    }

    public void scheduleNextOccurrence(LocalDateTime value) {
        nextOccurrenceAt = value;
    }

    public void stopRecurrence() {
        recurrenceFrequency = "NONE";
        nextOccurrenceAt = null;
    }

    @Column(name = "recurrence_end_date")
    private LocalDate recurrenceEndDate;

    @Column(name = "recurrence_source_todo_item_id")
    private Long recurrenceSourceTodoItemId;

    @Column(name = "completed_by_club_profile_id")
    private Long completedByClubProfileId;

    @Column(name = "completed_at")
    private LocalDateTime completedAt;
}
