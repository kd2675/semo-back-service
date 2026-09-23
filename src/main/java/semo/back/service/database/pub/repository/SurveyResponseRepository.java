package semo.back.service.database.pub.repository;

import java.util.*;

import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;

import semo.back.service.database.pub.entity.SurveyResponse;

public interface SurveyResponseRepository extends JpaRepository<SurveyResponse, Long> {

    Optional<SurveyResponse> findBySurveyIdAndClubProfileId(Long surveyId, Long clubProfileId);

    List<SurveyResponse> findBySurveyIdInAndClubProfileId(List<Long> surveyIds, Long clubProfileId);

    long countBySurveyId(Long surveyId);
}
