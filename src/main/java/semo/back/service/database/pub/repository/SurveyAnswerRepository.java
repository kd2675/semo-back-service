package semo.back.service.database.pub.repository;

import java.util.*;

import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;

import semo.back.service.database.pub.entity.SurveyAnswer;

public interface SurveyAnswerRepository extends JpaRepository<SurveyAnswer, Long> {

    List<SurveyAnswer> findByResponseId(Long responseId);

    void deleteByResponseId(Long responseId);

    interface Count {
        Long getQuestionId();

        Long getAnswered();

        Double getAverage();
    }

    @Query(
            "select a.questionId as questionId, count(a) as answered, avg(a.ratingValue) as average from SurveyAnswer a where a.questionId in :ids group by a.questionId")
    List<Count> aggregate(List<Long> ids);

    interface Rating {
        Long getQuestionId();

        Integer getRating();

        Long getCount();
    }

    @Query(
            "select a.questionId as questionId, a.ratingValue as rating, count(a) as count from SurveyAnswer a where a.questionId in :ids and a.ratingValue is not null group by a.questionId,a.ratingValue")
    List<Rating> ratings(List<Long> ids);

    interface Text {
        Long getResponseId();

        String getMemberName();

        String getText();

        java.time.LocalDateTime getSubmittedAt();
    }

    @Query(
            "select r.responseId as responseId, r.memberName as memberName, a.textValue as text, r.submittedAt as submittedAt from SurveyAnswer a join SurveyResponse r on r.responseId=a.responseId where a.questionId=:id and a.textValue is not null order by a.answerId desc")
    Slice<Text> texts(Long id, Pageable page);
}
