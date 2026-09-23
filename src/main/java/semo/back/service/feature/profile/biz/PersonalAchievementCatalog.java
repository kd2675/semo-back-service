package semo.back.service.feature.profile.biz;

import java.util.ArrayList;
import java.util.List;

import semo.back.service.feature.profile.vo.PersonalSpaceContracts.Challenge;

/** Stable account achievement definitions, independent of source-ledger querying and sharing consent. */
public final class PersonalAchievementCatalog {
    private PersonalAchievementCatalog() {}

    public enum Metric {
        JOINED_CLUBS,
        ATTENDANCE,
        ACTIVE_MONTHS,
        VOLUNTEER_MINUTES,
        RECOGNITIONS,
        COMPLETED_TODOS,
        MENTORS,
        MENTEES,
        COMPLETED_DUTIES,
        DRIVEN_CARPOOLS,
        RIDDEN_CARPOOLS,
        RETURNED_LOANS,
        TOURNAMENTS,
        TOURNAMENT_PODIUMS,
        TOURNAMENT_WINS,
        CLOSED_VOTES,
        RETURNED_FINDS
    }

    public static final List<Definition> DEFINITIONS = definitions();

    public record Definition(
            String id,
            String title,
            String description,
            String rewardType,
            String category,
            Metric metric,
            long target,
            String unit,
            int tier,
            String evidenceLabel) {

        public Challenge evaluate(long value) {
            long current = Math.max(0, value);

            return new Challenge(
                    id,
                    title,
                    description,
                    rewardType,
                    category,
                    current,
                    target,
                    unit,
                    current >= target,
                    tier,
                    evidenceLabel,
                    null);
        }
    }

    private static List<Definition> definitions() {
        var rows = new ArrayList<Definition>();

        add(
                rows,
                "first-club",
                "첫 발걸음",
                "첫 모임에 가입했어요. 승인 대기 중인 신청은 포함하지 않아요.",
                "MEDAL",
                "JOIN",
                Metric.JOINED_CLUBS,
                1,
                "개",
                1,
                "가입 기록");
        series(
                rows,
                "ATTENDANCE",
                Metric.ATTENDANCE,
                "회",
                "운영자가 출석·지각으로 확인한 일정 참여예요. 참석 신청과 취소된 일정은 제외해요.",
                "운영자 출석 확인",
                new long[] {1, 5, 10, 20, 50, 100},
                new String[] {
                    "first-meeting",
                    "five-meetings",
                    "ten-meetings",
                    "twenty-meetings",
                    "fifty-meetings",
                    "hundred-meetings"
                },
                new String[] {
                    "반가운 첫 만남", "꾸준한 발걸음", "열 번의 약속", "함께 만든 스무 장면", "쉰 번의 만남", "백 번의 동행"
                });
        series(
                rows,
                "CONSISTENCY",
                Metric.ACTIVE_MONTHS,
                "개월",
                "확인된 출석이 있는 서로 다른 달을 모아요. 연속일 필요가 없고, 쉬어간 달 때문에 기록을 잃지 않아요.",
                "출석한 달 · 한국 날짜",
                new long[] {3, 6, 12},
                new String[] {"three-active-months", "six-active-months", "twelve-active-months"},
                new String[] {"세 달의 흔적", "여섯 달의 연결", "열두 달의 이야기"});
        series(
                rows,
                "VOLUNTEER",
                Metric.VOLUNTEER_MINUTES,
                "분",
                "모임 운영자가 승인한 봉사시간을 더해요. 신청 중이거나 인정이 취소된 시간은 제외해요.",
                "승인된 봉사시간",
                new long[] {60, 300, 600, 1200, 3000, 6000},
                new String[] {
                    "first-volunteer",
                    "five-volunteer-hours",
                    "ten-volunteer-hours",
                    "twenty-volunteer-hours",
                    "fifty-volunteer-hours",
                    "hundred-volunteer-hours"
                },
                new String[] {
                    "나눔의 시작", "다섯 시간의 온기", "함께 나눈 열 시간", "스무 시간의 손길", "쉰 시간의 마음", "백 시간의 나눔"
                });
        series(
                rows,
                "RECOGNITION",
                Metric.RECOGNITIONS,
                "건",
                "운영자가 승인한 자격·수료 인정 기록을 모아요. 갱신 전 기록도 포함하며 취소된 인정은 제외해요. 법정 자격을 뜻하지 않아요.",
                "모임의 승인 기록",
                new long[] {1, 3, 5, 10},
                new String[] {
                    "first-recognition",
                    "three-recognitions",
                    "five-recognitions",
                    "ten-recognitions"
                },
                new String[] {"배움의 결실", "세 번의 배움", "배움을 잇는 사람", "열 번의 성장"});
        series(
                rows,
                "CONTRIBUTION",
                Metric.COMPLETED_TODOS,
                "건",
                "본인에게 배정된 모임 할 일 중 완료된 기록이에요. 공동 담당 업무는 한 번만 세고, 재개된 업무는 제외해요. 별도 운영자 인증을 뜻하지 않아요.",
                "담당 업무 완료 기록",
                new long[] {1, 5, 10, 30},
                new String[] {
                    "first-contribution",
                    "five-contributions",
                    "ten-contributions",
                    "thirty-contributions"
                },
                new String[] {"내 몫의 첫 완성", "든든한 다섯 손길", "함께 만든 열 가지", "서른 번의 기여"});
        series(
                rows,
                "MENTORING",
                Metric.MENTORS,
                "명",
                "서로 수락한 멘토링에서 만난 멘토 수예요. 같은 사람은 모임·프로그램이 달라도 한 번만 세요. 진행·종결된 연결을 포함하며 교육 수료를 뜻하지 않아요.",
                "멘토링 양측 수락 · 서로 다른 멘토",
                new long[] {1, 3, 5, 10},
                new String[] {"first-mentor", "three-mentors", "five-mentors", "ten-mentors"},
                new String[] {"배움을 여는 인연", "세 갈래의 배움", "다섯 시선의 발견", "열 사람에게 배운 길"});
        series(
                rows,
                "MENTORING",
                Metric.MENTEES,
                "명",
                "멘토로서 양쪽이 수락한 서로 다른 멘티 수예요. 같은 사람과 다시 연결해도 중복되지 않아요. 진행·종결된 관계를 포함하며 지도 성과나 수료 인증은 아니에요.",
                "멘토링 양측 수락 · 서로 다른 멘티",
                new long[] {1, 3, 5, 10},
                new String[] {"first-mentee", "three-mentees", "five-mentees", "ten-mentees"},
                new String[] {"누군가의 길잡이", "세 사람의 나침반", "다섯 성장을 응원하다", "열 사람을 밝힌 등불"});
        series(
                rows,
                "DUTY",
                Metric.COMPLETED_DUTIES,
                "회",
                "종료 시각이 지나고 운영자가 완료 처리한 본인 당번 배정을 모아요. 취소·해제·아직 진행 중인 배정은 제외하고 같은 당번은 한 번만 세요.",
                "운영자의 당번 완료 기록",
                new long[] {1, 3, 5, 10, 20, 50},
                new String[] {
                    "first-duty",
                    "three-duties",
                    "five-duties",
                    "ten-duties",
                    "twenty-duties",
                    "fifty-duties"
                },
                new String[] {
                    "처음 지킨 내 자리",
                    "세 번의 든든한 자리",
                    "다섯 번의 맡은 시간",
                    "열 번의 책임감",
                    "스무 번의 믿음직한 손길",
                    "쉰 번을 지킨 동료"
                });
        series(
                rows,
                "CARPOOL",
                Metric.DRIVEN_CARPOOLS,
                "회",
                "다른 회원의 승인된 동승을 포함해 운전자로 완료한 카풀이에요. 도착 예정 시각이 지난 완료 기록만 세며, 빈 운행이나 취소된 동승은 제외해요.",
                "운전자 완료 처리 · 동승자 있는 운행",
                new long[] {1, 3, 5, 10},
                new String[] {"first-drive", "three-drives", "five-drives", "ten-drives"},
                new String[] {"빈자리를 나누다", "세 번의 함께 가는 길", "다섯 번의 동행 운전", "열 번의 따뜻한 운행"});
        series(
                rows,
                "CARPOOL",
                Metric.RIDDEN_CARPOOLS,
                "회",
                "동승 승인을 받고 운전자가 완료 처리한 카풀이에요. 같은 운행은 한 번만 세고 미승인·취소된 신청과 미래 운행은 제외해요.",
                "승인 동승 · 운전자의 완료 기록",
                new long[] {1, 3, 5, 10},
                new String[] {"first-carpool", "three-carpools", "five-carpools", "ten-carpools"},
                new String[] {"첫 동승의 설렘", "길 위의 세 인연", "다섯 여정의 친구", "함께 도착한 열 번"});
        series(
                rows,
                "STEWARDSHIP",
                Metric.RETURNED_LOANS,
                "건",
                "실제로 대여한 공용 물품 중 운영자가 반납 확인한 본인 기록이에요. 신청·승인·대여 중인 건은 제외해요. 반납 확인 시각으로 정시 반납 여부를 평가하지 않아요.",
                "운영자의 물품 반납 확인",
                new long[] {1, 3, 5, 10},
                new String[] {"first-return", "three-returns", "five-returns", "ten-returns"},
                new String[] {"제자리로 돌려놓기", "세 번의 바른 마무리", "다섯 번의 소중한 약속", "열 번의 책임 있는 사용"});
        series(
                rows,
                "TOURNAMENT",
                Metric.TOURNAMENTS,
                "회",
                "종료일이 지난 승인 대회에서 체크인된 본인 신청 또는 등록된 팀 참가를 모아요. 팀 체크인은 팀 참가 기록이며 개인별 출석 인증은 아니에요. 중복 신청·명단 경로는 대회당 한 번만 세요.",
                "종료 대회 · 개인 또는 등록 팀 체크인",
                new long[] {1, 3, 5, 10},
                new String[] {
                    "first-tournament", "three-tournaments", "five-tournaments", "ten-tournaments"
                },
                new String[] {"첫 출전의 설렘", "세 무대의 경험", "다섯 번의 도전장", "열 무대를 건너"});
        add(
                rows,
                "first-podium",
                "첫 시상대",
                "종료된 승인 대회에서 본인 또는 등록 팀이 체크인되고 운영자가 1~3위를 기록했어요. 달성하기 전의 취소·삭제·체크인 철회나 순위 정정은 반영돼요. 이미 받은 트로피는 유지돼요.",
                "TROPHY",
                "TOURNAMENT",
                Metric.TOURNAMENT_PODIUMS,
                1,
                "회",
                5,
                "운영자 기록 · 개인 또는 등록 팀 1~3위");
        add(
                rows,
                "first-victory",
                "첫 우승의 순간",
                "종료된 승인 대회에서 본인 또는 등록 팀이 체크인되고 운영자가 1위를 기록했어요. 달성하기 전의 취소·삭제·체크인 철회나 순위 정정은 반영돼요. 이미 받은 트로피는 유지돼요.",
                "TROPHY",
                "TOURNAMENT",
                Metric.TOURNAMENT_WINS,
                1,
                "회",
                6,
                "운영자 기록 · 개인 또는 등록 팀 1위");
        series(
                rows,
                "VOICE",
                Metric.CLOSED_VOTES,
                "회",
                "선택을 남긴 뒤 마감된 모임 투표를 모아요. 여러 선택지를 골라도 투표당 한 번만 세고 진행 중인 투표는 제외해요. 선택 내용은 트로피에 표시하지 않아요.",
                "마감된 투표 · 본인의 선택 기록",
                new long[] {1, 5, 10, 25},
                new String[] {"first-vote", "five-votes", "ten-votes", "twenty-five-votes"},
                new String[] {"내 의견의 첫 한 표", "다섯 번의 함께한 선택", "열 번의 목소리", "스물다섯 번의 함께 결정"});
        series(
                rows,
                "REUNION",
                Metric.RETURNED_FINDS,
                "건",
                "내가 등록한 습득물 중 다른 주인의 소유 확인과 운영자 인계가 끝난 물품을 모아요. 단순 등록·신청 승인·보관 종료는 제외하며, 인계 후 보관 종료된 기록은 남아요.",
                "소유 확인 · 운영자의 인계 완료",
                new long[] {1, 3, 5, 10},
                new String[] {"first-reunion", "three-reunions", "five-reunions", "ten-reunions"},
                new String[] {"주인을 찾은 첫 물건", "세 번의 반가운 재회", "다섯 번의 돌아온 안심", "열 번의 돌아온 미소"});

        return List.copyOf(rows);
    }

    private static void series(
            List<Definition> rows,
            String category,
            Metric metric,
            String unit,
            String description,
            String evidence,
            long[] targets,
            String[] ids,
            String[] titles) {
        if (targets.length != ids.length || ids.length != titles.length) {
            throw new IllegalArgumentException("Achievement series lengths must match");
        }

        for (int i = 0; i < targets.length; i++) {
            String type =
                    i == 0 ? "MEDAL" : i == targets.length - 1 || i == 3 ? "CERTIFICATE" : "TROPHY";

            add(
                    rows,
                    ids[i],
                    titles[i],
                    description,
                    type,
                    category,
                    metric,
                    targets[i],
                    unit,
                    i + 1,
                    evidence);
        }
    }

    private static void add(
            List<Definition> rows,
            String id,
            String title,
            String description,
            String type,
            String category,
            Metric metric,
            long target,
            String unit,
            int tier,
            String evidence) {
        rows.add(
                new Definition(
                        id,
                        title,
                        description,
                        type,
                        category,
                        metric,
                        target,
                        unit,
                        tier,
                        evidence));
    }
}
