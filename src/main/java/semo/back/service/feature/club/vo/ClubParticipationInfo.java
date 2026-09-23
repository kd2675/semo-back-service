package semo.back.service.feature.club.vo;

import jakarta.validation.constraints.Size;

import semo.back.service.database.pub.entity.Club;

/** Optional public guidance; a missing fee guide never implies free participation. */
public record ClubParticipationInfo(
        @Size(max = 300, message = "참여 대상 안내는 300자 이하여야 합니다.") String targetAudience,
        @Size(max = 200, message = "정기모임 안내는 200자 이하여야 합니다.") String meetingSchedule,
        @Size(max = 300, message = "회비·비용 안내는 300자 이하여야 합니다.") String feeGuide) {

    public static ClubParticipationInfo from(Club club) {
        return new ClubParticipationInfo(
                club.getTargetAudience(), club.getMeetingSchedule(), club.getFeeGuide());
    }
}
