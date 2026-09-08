package semo.back.service.feature.position.vo;

import java.util.List;

/** Server-calculated delegation delta, not an override of normal member or OWNER/ADMIN access. */
public record ClubPositionAssignmentPreviewResponse(String revision, List<MemberChange> members) {
    public record MemberChange(
            Long clubMemberId,
            String displayName,
            boolean fullAdmin,
            List<String> addedPositions,
            List<String> removedPositions,
            List<String> remainingPositions,
            List<String> addedPermissions,
            List<String> removedPermissions,
            List<String> retainedPermissions
    ) {}
}
