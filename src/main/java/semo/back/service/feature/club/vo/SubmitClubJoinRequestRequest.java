package semo.back.service.feature.club.vo;

import jakarta.validation.constraints.Size;
import jakarta.validation.Valid;

import semo.back.service.feature.profile.vo.ShowcaseContracts.ShareSelection;

public record SubmitClubJoinRequestRequest(
        @Size(max = 500) String requestMessage, @Valid ShareSelection showcase) {

    public SubmitClubJoinRequestRequest(String requestMessage) {
        this(requestMessage, null);
    }
}
