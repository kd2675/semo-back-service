package semo.back.service.feature.club.vo;

public enum ClubActivityCategory {
    SPORTS("운동"),
    STUDY("스터디"),
    CULTURE("문화"),
    VOLUNTEER("봉사"),
    NETWORKING("교류"),
    OTHER("기타");

    private final String label;

    ClubActivityCategory(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
