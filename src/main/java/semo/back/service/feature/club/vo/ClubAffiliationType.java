package semo.back.service.feature.club.vo;

public enum ClubAffiliationType {
    INDEPENDENT("자율 모임"),
    SCHOOL("학교 모임"),
    COMPANY("직장 모임"),
    LOCAL("지역 모임");

    private final String label;

    ClubAffiliationType(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
