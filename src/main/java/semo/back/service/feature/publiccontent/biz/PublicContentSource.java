package semo.back.service.feature.publiccontent.biz;

import java.util.List;

/** Member-public source fields only. Private workflow rows never enter this registry. */
public record PublicContentSource(String key, String label, String table, String id, String title,
        String summary, String status, String visible, String start, String end, String dateLabel, String route) {
    public static final List<PublicContentSource> ALL = List.of(
        new PublicContentSource("RANDOM_WHEEL", "돌림판", "wheel_record", "wheel_id", "title", "description", "status_code", "1=1", "null", "null", "", "wheels/{id}"),
        new PublicContentSource("FREE_RAFFLE", "무료 추첨", "raffle_campaign", "raffle_id", "title", "prize_description", "status_code", "deleted=false and status_code<>'DRAFT'", "null", "null", "", "raffles/{id}"),
        new PublicContentSource("MANITTO", "마니또·비밀 친구", "manitto_campaign", "manitto_id", "title", "description", "status_code", "1=1", "null", "null", "", "manitto/{id}"),
        new PublicContentSource("HELP_REQUEST", "일회성 도움 요청", "help_request", "help_request_id", "title", "body", "status_code", "1=1", "help_date", "help_date", "도움 예정일", "help-requests/{id}"),
        new PublicContentSource("MEMBER_QA", "회원 Q&A", "qa_question", "question_id", "title", "body", "status_code", "deleted=false and hidden=false", "null", "null", "", "questions/{id}"),
        new PublicContentSource("SURVEY", "설문조사", "survey_form", "survey_id", "title", "description", "status_code", "deleted=false and status_code in ('OPEN','CLOSED')", "null", "null", "", "surveys/{id}"),
        new PublicContentSource("MEMBER_MARKET", "회원 장터", "market_item", "item_id", "title", "description", "status_code", "hidden=false and status_code in ('OPEN','RESERVED','COMPLETED')", "null", "null", "", "marketplace/{id}"),
        new PublicContentSource("CLUB_EXCHANGE", "모임 간 교류", "(select e.exchange_id,e.club_id,e.club_id as host_club_id,e.title,e.description,e.status_code,e.starts_at,e.ends_at,e.create_date from club_exchange e union all select e.exchange_id,p.club_id,e.club_id as host_club_id,e.title,e.description,e.status_code,e.starts_at,e.ends_at,e.create_date from club_exchange e join exchange_participation p on p.exchange_id=e.exchange_id and p.status_code='CONFIRMED') exchange_source", "exchange_id", "title", "description", "case when status_code='OPEN' and starts_at<=CURRENT_TIMESTAMP then 'CLOSED' else status_code end", "exists(select 1 from club c where c.club_id=exchange_source.host_club_id and c.active=true) and exists(select 1 from feature_activation f where f.club_id=exchange_source.host_club_id and f.feature_key='CLUB_EXCHANGE' and f.enabled=true)", "starts_at", "ends_at", "교류 일정", "exchanges/{id}"),
        new PublicContentSource("TOURNAMENT_RECORD", "대회", "tournament_record", "tournament_record_id", "title", "summary_text", "approval_status", "deleted = false and approval_status = 'APPROVED' and shared_to_board = false and shared_to_calendar = false and cancelled_at is null", "null", "null", "", "tournaments/{id}"),
        new PublicContentSource("BRACKET", "대진표", "bracket_record", "bracket_record_id", "title", "summary_text", "approval_status", "deleted = false and approval_status = 'APPROVED'", "null", "null", "", "brackets/{id}"),
        new PublicContentSource("DECISION_LOG", "회의록·결정", "decision_record", "decision_record_id", "title", "decision_content", "status_code", "deleted = false and visibility_scope = 'MEMBERS' and status_code in ('CONFIRMED','SUPERSEDED')", "effective_date", "effective_date", "적용일", "decisions#decision-{id}"),
        new PublicContentSource("ACTIVITY_ALBUM", "활동 앨범", "activity_album", "album_id", "title", "description", "status_code", "status_code = 'PUBLISHED'", "activity_date", "activity_date", "활동일", "albums/{id}"),
        new PublicContentSource("TRAINING_COURSE", "강의·레슨 안내", "course_cohort", "cohort_id", "title", "description", "case when status_code in ('OPEN','ACTIVE') then 'PUBLISHED' else status_code end", "status_code in ('PUBLISHED','OPEN','ACTIVE')", "null", "null", "", "courses/{id}"),
        new PublicContentSource("CLUB_RULES", "모임 회칙", "club_rule_version v", "rule_version_id", "title", "change_reason",
            "case when cancelled_at is not null then 'CANCELLED' when exists (select 1 from club_rule r where r.rule_id = v.rule_id and r.archived_at is not null) then 'ARCHIVED' else 'PUBLISHED' end",
            "1 = 1", "effective_date", "effective_date", "시행일", "rules/versions/{id}"),
        new PublicContentSource("DOCUMENT_LIBRARY", "문서 자료실", "document_record", "document_id", "published_title", "''", "status_code", "status_code = 'PUBLISHED' and published_version > 0", "null", "null", "", "documents/{id}"),
        new PublicContentSource("GROUP_BUY", "공동구매", "group_buy_campaign", "group_buy_campaign_id", "title", "description", "status_code", "status_code in ('OPEN','CLOSED','DISTRIBUTING','COMPLETED','CANCELLED')", "closes_at", "closes_at", "신청 마감", "group-buy?campaignId={id}"),
        new PublicContentSource("LOST_FOUND", "분실물", "lost_found_item", "item_id", "title", "description", "status_code", "status_code in ('OPEN','CLAIM_APPROVED','HANDED_OVER')", "found_date", "found_date", "습득일", "lost-found/{id}"),
        new PublicContentSource("TODO", "업무 모집", "todo_item", "todo_item_id", "title", "description", "status_code", "assignment_mode = 'OPEN_SUPPORT' and responsible_position_id is null and status_code in ('OPEN','IN_PROGRESS')", "coalesce(work_start_at, due_at)", "coalesce(work_end_at, work_start_at, due_at)", "업무일", "todos#todo-{id}"),
        new PublicContentSource("EQUIPMENT_RENTAL", "공용물품", "equipment_item", "equipment_item_id", "name", "description", "'ACTIVE'", "active = true", "null", "null", "", "equipment"),
        new PublicContentSource("SPACE_RESERVATION", "예약 공간", "reservation_space", "reservation_space_id", "name", "description", "'ACTIVE'", "active = true", "null", "null", "", "reservations"),
        new PublicContentSource("CONSUMABLE_STOCK", "소모품", "consumable_item", "consumable_item_id", "name", "description", "'ACTIVE'", "active = true", "null", "null", "", "consumables"),
        new PublicContentSource("FACILITY_MAINTENANCE", "시설 안내", "maintenance_facility", "maintenance_facility_id", "name", "location", "'ACTIVE'", "active = true", "next_inspection_due_date", "next_inspection_due_date", "점검 예정", "maintenance"),
        new PublicContentSource("SHIFT_DUTY", "교대·당번", "duty_shift", "duty_shift_id", "title", "instructions", "status_code", "status_code in ('OPEN','COMPLETED','CANCELLED')", "starts_at", "ends_at", "당번 일정", "duties?shiftId={id}"),
        new PublicContentSource("CARPOOL", "카풀", "carpool_ride", "carpool_ride_id", "title", "instructions", "status_code", "status_code in ('OPEN','COMPLETED','CANCELLED')", "departs_at", "arrives_at", "이동 일정", "carpool?rideId={id}"),
        new PublicContentSource("MENTORING", "멘토링", "mentoring_program", "mentoring_program_id", "title", "description", "status_code", "status_code in ('OPEN','CLOSED')", "null", "null", "", "mentoring?programId={id}"),
        new PublicContentSource("MEMBERSHIP_BENEFIT", "회원 혜택", "membership_benefit", "membership_benefit_id", "title", "description", "status_code", "status_code in ('ACTIVE','PAUSED','CLOSED')", "starts_on", "ends_on", "혜택 기간", "benefits?benefitId={id}"),
        new PublicContentSource("SPONSORSHIP", "후원·협력", "sponsorship_agreement", "sponsorship_agreement_id", "title", "public_summary", "status_code", "status_code in ('ACTIVE','CLOSED','TERMINATED')", "starts_on", "coalesce(terminated_on, ends_on)", "협력 기간", "sponsorships?agreementId={id}"),
        new PublicContentSource("LOCKER_ALLOCATION", "사물함 안내", "locker_resource", "locker_resource_id", "resource_label", "description", "'ACTIVE'", "active = true", "null", "null", "", "lockers"),
        new PublicContentSource("ACTIVITY_QUALIFICATION", "자격·수료 안내", "qualification_type", "qualification_type_id", "title", "description", "case when accepting_applications = true then 'ACTIVE' else 'PAUSED' end", "1 = 1", "null", "null", "", "qualifications?view=types&typeId={id}")
    );

    public String sql() {
        return "select '" + key + "' as kind, " + id + " as content_id, " + title + " as title, "
                + "substring(coalesce(" + summary + ", ''), 1, 300) as summary, " + status + " as status, "
                + "cast(" + start + " as date) as start_date, cast(" + end + " as date) as end_date, create_date as published_at "
                + "from " + table + " where club_id = :clubId and (" + visible + ")";
    }
}
