package semo.back.service.database.pub.repository;

import java.util.Optional;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.hibernate.Session;
import org.springframework.stereotype.Repository;

import semo.back.service.feature.publiccontent.biz.PublicContentSource;

/** Uses the existing member-public field and visibility allowlist; never copies source bodies. */
@Repository
public class ScrapSourceRepository {
    @PersistenceContext(unitName = "pubEntityManager")
    private EntityManager entityManager;

    public Optional<String> accessibleClubName(Long profileId, Long clubId, String kind) {
        return entityManager
                .unwrap(Session.class)
                .createNativeQuery(
                        """
                select c.name from club c
                join club_member m on m.club_id = c.club_id and m.profile_id = :profileId and m.membership_status = 'ACTIVE'
                join feature_activation f on f.club_id = c.club_id and f.feature_key = :kind and f.enabled = true
                where c.club_id = :clubId and c.active = true
                """,
                        String.class)
                .setParameter("profileId", profileId)
                .setParameter("clubId", clubId)
                .setParameter("kind", kind)
                .getResultStream()
                .findFirst();
    }

    public Optional<String> basicTitle(Long clubId, String kind, Long resourceId) {
        String query =
                "NOTICE".equals(kind)
                        ? "select n.title from ClubNotice n where n.clubId = :clubId and n.noticeId = :id and n.deleted = false"
                        : "select e.title from ClubScheduleEvent e where e.clubId = :clubId and e.eventId = :id";

        return entityManager
                .createQuery(query, String.class)
                .setParameter("clubId", clubId)
                .setParameter("id", resourceId)
                .getResultStream()
                .findFirst();
    }

    public Optional<String> title(Long clubId, PublicContentSource source, Long resourceId) {
        return entityManager
                .unwrap(Session.class)
                .createNativeQuery(
                        "select title from ("
                                + source.sql()
                                + ") scrap_source where content_id = :resourceId",
                        String.class)
                .setParameter("clubId", clubId)
                .setParameter("resourceId", resourceId)
                .setMaxResults(1)
                .getResultStream()
                .findFirst();
    }
}
