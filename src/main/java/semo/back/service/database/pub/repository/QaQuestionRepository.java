package semo.back.service.database.pub.repository;

import java.util.*;

import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;

import semo.back.service.database.pub.entity.QaQuestion;

public interface QaQuestionRepository extends JpaRepository<QaQuestion, Long> {
    Optional<QaQuestion> findByQuestionIdAndClubIdAndDeletedFalse(Long questionId, Long clubId);

    Optional<QaQuestion> findByClubIdAndAuthorProfileIdAndRequestKey(
            Long clubId, Long authorProfileId, String requestKey);

    @Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query(
            "select q from QaQuestion q where q.clubId=:clubId and q.questionId=:id and q.deleted=false")
    Optional<QaQuestion> lock(Long clubId, Long id);

    @Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select q from QaQuestion q where q.clubId=:clubId and q.questionId=:id")
    Optional<QaQuestion> lockIncludingDeleted(Long clubId, Long id);

    @Query(
            "select q from QaQuestion q where q.clubId=:clubId and q.deleted=false and (:admin=true or q.hidden=false) and (:mine=false or q.authorProfileId=:profileId) and (:status='ALL' or (:status='HIDDEN' and q.hidden=true) or q.statusCode=:status) and (:query='' or lower(q.title) like :query escape '!' or lower(q.body) like :query escape '!') order by q.questionId desc")
    Slice<QaQuestion> search(
            Long clubId,
            Long profileId,
            boolean admin,
            boolean mine,
            String status,
            String query,
            Pageable page);

    long countByClubIdAndDeletedFalseAndHiddenFalseAndStatusCode(Long clubId, String statusCode);
}
