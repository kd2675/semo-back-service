package semo.back.service.feature.profile.vo;

import jakarta.validation.constraints.Size;

public record ActivityRegion(
        @Size(max = 20) String regionScope,
        @Size(max = 10) String regionDepth1Code,
        @Size(max = 10) String regionDepth2Code
) { }
