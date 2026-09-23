package semo.back.service.database.pub.repository;

import java.util.*;

import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;

import semo.back.service.database.pub.entity.QaAnswer;

public interface QaAnswerRepository extends JpaRepository<QaAnswer, Long> {
    Optional<QaAnswer> findByAnswerIdAndQuestionIdAndDeletedFalse(Long answerId, Long questionId);

    @Query(
            "select a from QaAnswer a where a.questionId=:id and a.deleted=false and (:admin=true or a.hidden=false) and (:accepted is null or a.answerId<>:accepted) order by a.answerId desc")
    Slice<QaAnswer> list(Long id, boolean admin, Long accepted, Pageable page);

    interface Count {
        Long getQuestionId();

        Long getTotal();
    }

    @Query(
            "select a.questionId as questionId, count(a) as total from QaAnswer a where a.questionId in :ids and a.deleted=false and (:admin=true or a.hidden=false) group by a.questionId")
    List<Count> counts(List<Long> ids, boolean admin);
}
