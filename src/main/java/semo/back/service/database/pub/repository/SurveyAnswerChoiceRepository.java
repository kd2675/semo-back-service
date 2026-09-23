package semo.back.service.database.pub.repository;

import java.util.*;

import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;

import semo.back.service.database.pub.entity.SurveyAnswerChoice;

public interface SurveyAnswerChoiceRepository extends JpaRepository<SurveyAnswerChoice, Long> {

    List<SurveyAnswerChoice> findByResponseId(Long responseId);

    void deleteByResponseId(Long responseId);

    interface Count {
        Long getQuestionId();

        Long getOptionId();

        Long getCount();
    }

    @Query(
            "select c.questionId as questionId, c.optionId as optionId, count(c) as count from SurveyAnswerChoice c where c.questionId in :ids group by c.questionId,c.optionId")
    List<Count> aggregate(List<Long> ids);
}
