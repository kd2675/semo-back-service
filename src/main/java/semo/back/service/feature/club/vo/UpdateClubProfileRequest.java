package semo.back.service.feature.club.vo;

public record UpdateClubProfileRequest(
        String displayName,
        String avatarFileName,
        Boolean removeAvatar,
        String tagline
) {
    public UpdateClubProfileRequest(String displayName, String avatarFileName, Boolean removeAvatar) {
        this(displayName, avatarFileName, removeAvatar, null);
    }
}
