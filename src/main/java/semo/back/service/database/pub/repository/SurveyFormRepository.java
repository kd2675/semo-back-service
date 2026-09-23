package semo.back.service.database.pub.repository;

import java.util.*;

import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;

import semo.back.service.database.pub.entity.SurveyForm;

public interface SurveyFormRepository extends JpaRepository<SurveyForm, Long> {

    Optional<SurveyForm> findBySurveyIdAndClubIdAndDeletedFalse(Long surveyId, Long clubId);

    Optional<SurveyForm> findByClubIdAndRequestKey(Long clubId, String requestKey);

    @Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query(
            "select s from SurveyForm s where s.clubId=:clubId and s.surveyId=:id and s.deleted=false")
    Optional<SurveyForm> lock(Long clubId, Long id);

    @Query(
            "select s from SurveyForm s where s.clubId=:clubId and s.deleted=false and (:operator=true or s.statusCode<>'DRAFT') and (:status='ALL' or s.statusCode=:status) and (:query='' or lower(s.title) like :query escape '!') order by s.surveyId desc")
    Slice<SurveyForm> search(
            Long clubId, boolean operator, String status, String query, Pageable page);

    @Query(
            "select count(s) from SurveyForm s where s.clubId=:clubId and s.deleted=false and s.statusCode='OPEN' and not exists(select r.responseId from SurveyResponse r where r.surveyId=s.surveyId and r.clubProfileId=:profileId)")
    long countPending(Long clubId, Long profileId);

    long countByClubIdAndDeletedFalseAndStatusCode(Long clubId, String statusCode);
}
