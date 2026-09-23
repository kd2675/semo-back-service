package semo.back.service.feature.club.vo;

public enum ClubActivityTagKey {
    TENNIS("테니스", ClubActivityCategory.SPORTS),
    RUNNING("러닝", ClubActivityCategory.SPORTS),
    HIKING("등산", ClubActivityCategory.SPORTS),
    CROSSFIT("크로스핏", ClubActivityCategory.SPORTS),
    CYCLING("사이클", ClubActivityCategory.SPORTS),
    SOCCER("축구", ClubActivityCategory.SPORTS),
    FUTSAL("풋살", ClubActivityCategory.SPORTS),
    BASKETBALL("농구", ClubActivityCategory.SPORTS),
    BADMINTON("배드민턴", ClubActivityCategory.SPORTS),
    SWIMMING("수영", ClubActivityCategory.SPORTS),
    YOGA("요가", ClubActivityCategory.SPORTS),
    PILATES("필라테스", ClubActivityCategory.SPORTS),
    CLIMBING("클라이밍", ClubActivityCategory.SPORTS),
    GOLF("골프", ClubActivityCategory.SPORTS),

    CODING("코딩", ClubActivityCategory.STUDY),
    ENGLISH("영어", ClubActivityCategory.STUDY),
    LANGUAGE("외국어", ClubActivityCategory.STUDY),
    DESIGN("디자인", ClubActivityCategory.STUDY),
    MARKETING("마케팅", ClubActivityCategory.STUDY),
    CAREER("커리어", ClubActivityCategory.STUDY),
    WRITING("글쓰기", ClubActivityCategory.STUDY),
    FINANCE("경제", ClubActivityCategory.STUDY),
    CERTIFICATION("자격증", ClubActivityCategory.STUDY),
    AI("AI", ClubActivityCategory.STUDY),
    DATA("데이터", ClubActivityCategory.STUDY),

    READING("독서", ClubActivityCategory.CULTURE),
    MOVIE("영화", ClubActivityCategory.CULTURE),
    MUSIC("음악", ClubActivityCategory.CULTURE),
    BAND("밴드", ClubActivityCategory.CULTURE),
    PHOTOGRAPHY("사진", ClubActivityCategory.CULTURE),
    DRAWING("드로잉", ClubActivityCategory.CULTURE),
    ART("미술", ClubActivityCategory.CULTURE),
    TRAVEL("여행", ClubActivityCategory.CULTURE),
    FOOD("맛집", ClubActivityCategory.CULTURE),
    COFFEE("커피", ClubActivityCategory.CULTURE),
    WINE("와인", ClubActivityCategory.CULTURE),
    BOARD_GAME("보드게임", ClubActivityCategory.CULTURE),
    PERFORMANCE("공연", ClubActivityCategory.CULTURE),
    EXHIBITION("전시", ClubActivityCategory.CULTURE),

    VOLUNTEERING("봉사", ClubActivityCategory.VOLUNTEER),
    ENVIRONMENT("환경", ClubActivityCategory.VOLUNTEER),
    ANIMAL_CARE("동물보호", ClubActivityCategory.VOLUNTEER),
    DONATION("기부", ClubActivityCategory.VOLUNTEER),
    COMMUNITY_SERVICE("지역사회", ClubActivityCategory.VOLUNTEER),
    EDUCATION_SUPPORT("교육지원", ClubActivityCategory.VOLUNTEER),

    NETWORKING("네트워킹", ClubActivityCategory.NETWORKING),
    MEETUP("밋업", ClubActivityCategory.NETWORKING),
    COMMUNITY("커뮤니티", ClubActivityCategory.NETWORKING),
    SOCIAL("친목", ClubActivityCategory.NETWORKING),
    FREELANCER("프리랜서", ClubActivityCategory.NETWORKING),
    CREATOR("창작자", ClubActivityCategory.NETWORKING),
    PROFESSIONAL("직무교류", ClubActivityCategory.NETWORKING);

    private final ClubActivityCategory category;
    private final String label;

    ClubActivityTagKey(String label, ClubActivityCategory category) {
        this.label = label;
        this.category = category;
    }

    public String label() {
        return label;
    }

    public ClubActivityCategory category() {
        return category;
    }
}
