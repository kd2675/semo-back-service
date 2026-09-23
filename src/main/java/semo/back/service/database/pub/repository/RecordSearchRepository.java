package semo.back.service.database.pub.repository;

import java.util.ArrayList;
import java.util.List;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.hibernate.Session;
import org.springframework.stereotype.Repository;

import semo.back.service.database.pub.entity.Club;
import semo.back.service.database.pub.entity.ClubMember;
import semo.back.service.database.pub.entity.ClubProfile;
import semo.back.service.database.pub.entity.ProfileUser;
import semo.back.service.feature.club.biz.policy.ClubAccessResolver.ClubAccess;
import semo.back.service.feature.recordsearch.biz.RecordSearchQuery;

@Repository
public class RecordSearchRepository {
    @PersistenceContext(unitName = "pubEntityManager")
    private EntityManager entityManager;

    public List<ClubAccess> activeAccesses(Long profileId) {
        return entityManager
                .createQuery(
                        """
                select c, m, cp, p from Club c, ClubMember m, ClubProfile cp, ProfileUser p
                where c.clubId = m.clubId and cp.clubMemberId = m.clubMemberId and p.profileId = m.profileId
                and p.profileId = :profileId and m.membershipStatus = 'ACTIVE' and c.active = true
                order by c.name, c.clubId
                """,
                        Object[].class)
                .setParameter("profileId", profileId)
                .getResultList()
                .stream()
                .map(
                        r ->
                                new ClubAccess(
                                        (Club) r[0],
                                        (ClubMember) r[1],
                                        (ClubProfile) r[2],
                                        (ProfileUser) r[3]))
                .toList();
    }

    public List<Object[]> search(
            Long profileId,
            RecordSearchQuery filter,
            List<Long> decisionClubs,
            List<Long> financeClubs) {
        List<String> sources = new ArrayList<>();

        if (includes(filter, "NOTICE")) {
            sources.add(
                    source(
                            "club_notice",
                            "NOTICE",
                            "NOTICE",
                            "notice_id",
                            "title",
                            "concat(coalesce(r.content,''),' ',coalesce(r.location_label,''))",
                            "coalesce(r.published_at,r.create_date)",
                            "r.deleted = false",
                            "'MEMBER'"));
        }

        if (includes(filter, "SCHEDULE")) {
            sources.add(
                    source(
                            "club_schedule_event",
                            "SCHEDULE",
                            "SCHEDULE_MANAGE",
                            "event_id",
                            "title",
                            "concat(coalesce(r.description,''),' ',coalesce(r.location_label,''),' ',coalesce(r.participation_condition_text,''))",
                            "r.start_at",
                            "1=1",
                            "'MEMBER'"));
        }

        if (includes(filter, "DECISION")) {
            sources.add(
                    source(
                            "decision_record",
                            "DECISION",
                            "DECISION_LOG",
                            "decision_record_id",
                            "title",
                            "concat(coalesce(r.decision_content,''),' ',coalesce(r.background_context,''),' ',coalesce(r.rationale,''))",
                            "coalesce(r.effective_date,r.meeting_at,r.confirmed_at,r.create_date)",
                            "r.deleted=false and ((r.visibility_scope='MEMBERS' and r.status_code in ('CONFIRMED','SUPERSEDED')) or r.club_id in (:decisionClubs))",
                            "case when r.visibility_scope='MEMBERS' and r.status_code in ('CONFIRMED','SUPERSEDED') then 'MEMBER' else 'ADMIN' end"));
        }

        if (includes(filter, "FINANCE")) {
            sources.add(
                    source(
                            "finance_obligation",
                            "FINANCE_OBLIGATION",
                            "FINANCE",
                            "finance_obligation_id",
                            "title",
                            "coalesce(r.note,'')",
                            "r.create_date",
                            "(r.club_id in (:financeClubs) or exists(select 1 from finance_payment p where p.club_id=r.club_id and p.finance_obligation_id=r.finance_obligation_id and p.club_profile_id=cp.club_profile_id))",
                            "case when r.club_id in (:financeClubs) then 'ADMIN' when exists(select 1 from finance_payment p where p.club_id=r.club_id and p.finance_obligation_id=r.finance_obligation_id and p.club_profile_id=cp.club_profile_id and p.payment_status_code in ('PENDING','OVERDUE')) then 'DUE' else 'HISTORY' end"));
            sources.add(
                    source(
                            "finance_request",
                            "FINANCE_REQUEST",
                            "FINANCE",
                            "finance_request_id",
                            "title",
                            "concat(coalesce(r.note,''),' ',coalesce(r.related_event_name,''))",
                            "r.create_date",
                            "(r.club_id in (:financeClubs) or r.requester_club_profile_id=cp.club_profile_id)",
                            "case when r.club_id in (:financeClubs) then concat('ADMIN_',r.request_type_code) else 'MEMBER' end"));
            sources.add(
                    source(
                            "finance_expense",
                            "FINANCE_EXPENSE",
                            "FINANCE",
                            "finance_expense_id",
                            "title",
                            "concat(coalesce(r.note,''),' ',coalesce(r.related_event_name,''))",
                            "r.spent_at",
                            "r.club_id in (:financeClubs)",
                            "'ADMIN'"));
        }

        StringBuilder sql =
                new StringBuilder(
                        "select * from ("
                                + String.join(" union all ", sources)
                                + ") results where 1=1");

        if (filter.clubId() != null) {
            sql.append(" and club_id=:clubId");
        }

        if (filter.from() != null) {
            sql.append(" and recorded_at>=:fromDate");
        }

        if (filter.to() != null) {
            sql.append(" and recorded_at<:untilDate");
        }

        for (int i = 0; i < filter.terms().size(); i++) {
            sql.append(" and locate(:term")
                    .append(i)
                    .append(",lower(concat(title,' ',body,' ',club_name)))>0");
        }

        sql.append(" order by recorded_at desc, source_kind asc, record_id desc, club_id desc");

        var query =
                entityManager
                        .unwrap(Session.class)
                        .createNativeQuery(sql.toString(), Object[].class)
                        .setParameter("profileId", profileId);

        if (includes(filter, "DECISION")) {
            query.setParameterList("decisionClubs", nonEmpty(decisionClubs));
        }

        if (includes(filter, "FINANCE")) {
            query.setParameterList("financeClubs", nonEmpty(financeClubs));
        }

        if (filter.clubId() != null) {
            query.setParameter("clubId", filter.clubId());
        }

        if (filter.from() != null) {
            query.setParameter("fromDate", filter.from().atStartOfDay());
        }

        if (filter.to() != null) {
            query.setParameter("untilDate", filter.to().plusDays(1).atStartOfDay());
        }

        for (int i = 0; i < filter.terms().size(); i++) {
            query.setParameter("term" + i, filter.terms().get(i));
        }

        return query.setFirstResult(filter.page() * 20).setMaxResults(21).getResultList();
    }

    // Only trusted source definitions are interpolated; every user value is a bound parameter.
    private String source(
            String table,
            String kind,
            String feature,
            String id,
            String title,
            String body,
            String date,
            String visible,
            String scope) {
        return "select r."
                + id
                + " as record_id,r.club_id,c.name as club_name,'"
                + kind
                + "' as source_kind,r."
                + title
                + " as title,"
                + body
                + " as body,"
                + date
                + " as recorded_at,"
                + scope
                + " as scope from "
                + table
                + " r"
                + " join club c on c.club_id=r.club_id and c.active=true"
                + " join club_member m on m.club_id=r.club_id and m.profile_id=:profileId and m.membership_status='ACTIVE'"
                + " join club_profile cp on cp.club_member_id=m.club_member_id"
                + " where exists(select 1 from feature_activation f where f.club_id=r.club_id and f.feature_key='"
                + feature
                + "' and f.enabled=true) and ("
                + visible
                + ")";
    }

    private boolean includes(RecordSearchQuery filter, String kind) {
        return "ALL".equals(filter.kind()) || kind.equals(filter.kind());
    }

    private List<Long> nonEmpty(List<Long> ids) {
        return ids.isEmpty() ? List.of(-1L) : ids;
    }
}
