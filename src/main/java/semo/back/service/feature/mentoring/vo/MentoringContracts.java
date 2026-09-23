package semo.back.service.feature.mentoring.vo;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import jakarta.validation.constraints.*;
import tools.jackson.databind.annotation.JsonDeserialize;

public final class MentoringContracts {
    private MentoringContracts() {}

    public enum Action {
        ENROLL_MENTOR,
        ENROLL_MENTEE,
        WITHDRAW,
        PROPOSE_MATCH,
        ACCEPT_MATCH,
        DECLINE_MATCH,
        CANCEL_MATCH,
        EXPIRE_MATCH,
        END_MATCH,
        CLOSE_PROGRAM
    }

    public record ProgramRequest(
            @NotBlank @Size(max = 120) String title,
            @NotBlank @Size(max = 2000) String description,
            @NotNull @Min(1) @Max(100) @JsonDeserialize(using = WholeNumberDeserializer.class)
                    Integer pairCapacity,
            @NotNull @Min(1) @Max(10) @JsonDeserialize(using = WholeNumberDeserializer.class)
                    Integer mentorCapacity,
            @Min(0) @JsonDeserialize(using = WholeNumberDeserializer.class)
                    Integer expectedVersion) {}

    public record EventRequest(
            @NotBlank String operationKey,
            @NotBlank String actionCode,
            @NotNull @Min(0) @JsonDeserialize(using = WholeNumberDeserializer.class)
                    Integer expectedVersion,
            @Min(1) @JsonDeserialize(using = WholeIdentifierDeserializer.class) Long enrollmentId,
            @Min(1) @JsonDeserialize(using = WholeIdentifierDeserializer.class)
                    Long mentorEnrollmentId,
            @Min(1) @JsonDeserialize(using = WholeIdentifierDeserializer.class)
                    Long menteeEnrollmentId,
            @Min(1) @JsonDeserialize(using = WholeIdentifierDeserializer.class) Long matchId,
            @NotBlank @Size(max = 1000) String note) {}

    public record Program(
            Long id,
            String title,
            String description,
            int pairCapacity,
            int mentorCapacity,
            long occupiedPairs,
            long availablePairs,
            String statusCode,
            int version,
            boolean mine,
            List<String> allowedActions) {}

    public record Enrollment(
            Long id,
            Long clubProfileId,
            String memberName,
            String roleCode,
            String note,
            String statusCode,
            boolean mine,
            boolean memberActive,
            long liveMatchCount,
            long availableSlots,
            LocalDateTime createdAt,
            LocalDateTime updatedAt,
            List<String> allowedActions) {}

    public record Match(
            Long id,
            Long mentorEnrollmentId,
            Long menteeEnrollmentId,
            Long mentorClubProfileId,
            Long menteeClubProfileId,
            String mentorName,
            String menteeName,
            String note,
            String statusCode,
            boolean mentorAccepted,
            boolean menteeAccepted,
            LocalDate responseDueDate,
            boolean mine,
            String myRoleCode,
            LocalDateTime createdAt,
            LocalDateTime updatedAt,
            List<String> allowedActions) {}

    public record Event(
            Long id,
            Long programId,
            Long enrollmentId,
            Long matchId,
            String actionCode,
            String fromStatusCode,
            String toStatusCode,
            String note,
            String actorName,
            String actorMode,
            String mentorName,
            String menteeName,
            int version,
            LocalDateTime createdAt) {}

    public record Home(
            Long clubId,
            String clubName,
            boolean canViewAdmin,
            boolean canManage,
            LocalDate serverToday,
            List<Program> programs,
            boolean hasMore,
            long pendingCount,
            long overdueCount,
            long waitingCount) {}

    public record Detail(
            Program program,
            List<Enrollment> enrollments,
            List<Match> matches,
            List<Event> events,
            boolean hasMoreEnrollments,
            boolean hasMoreMatches,
            boolean hasMoreEvents,
            int enrollmentPage,
            int matchPage,
            int eventPage,
            boolean canViewAdmin,
            boolean canManage,
            LocalDate serverToday) {}

    public record Selection(
            List<Enrollment> mentors,
            List<Enrollment> mentees,
            boolean hasMoreMentors,
            boolean hasMoreMentees,
            int mentorPage,
            int menteePage) {}
}
