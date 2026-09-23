package semo.back.service.database.pub.repository;

/** Club-scoped presentation of both active members and retained activity participants. */
public record ClubMemberDisplayRow(
        Long clubProfileId,
        String displayName,
        String avatarFileName,
        String roleCode,
        String membershipStatus) {

    public boolean active() {
        return "ACTIVE".equals(membershipStatus);
    }
}
