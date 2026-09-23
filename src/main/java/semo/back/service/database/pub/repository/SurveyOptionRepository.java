package semo.back.service.database.pub.repository;

import java.util.*;

import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;

import semo.back.service.database.pub.entity.SurveyOption;

public interface SurveyOptionRepository extends JpaRepository<SurveyOption, Long> {

    List<SurveyOption> findByQuestionIdInOrderBySortOrder(List<Long> questionIds);

    void deleteByQuestionIdIn(List<Long> questionIds);
}
