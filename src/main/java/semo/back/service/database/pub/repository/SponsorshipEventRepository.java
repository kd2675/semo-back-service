package semo.back.service.database.pub.repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import semo.back.service.database.pub.entity.SponsorshipEvent;

public interface SponsorshipEventRepository extends JpaRepository<SponsorshipEvent, Long> {
    Optional<SponsorshipEvent>
            findBySponsorshipEventIdAndSponsorshipObligationIdAndSponsorshipAgreementIdAndClubId(
                    Long id, Long obligationId, Long agreementId, Long clubId);

    @Query(
            "select e from SponsorshipEvent e where e.sponsorshipAgreementId = :agreementId and (:profileId is null or e.sponsorshipObligationId is null or exists (select o.sponsorshipObligationId from SponsorshipObligation o where o.sponsorshipObligationId = e.sponsorshipObligationId and o.assigneeProfileId = :profileId)) order by e.sponsorshipEventId desc")
    Page<SponsorshipEvent> findVisible(Long agreementId, Long profileId, Pageable pageable);

    long countBySponsorshipAgreementId(Long agreementId);

    @Query(
            "select max(e.sponsorshipEventId) from SponsorshipEvent e where e.sponsorshipObligationId = :obligationId and e.actionCode = 'SUBMIT_PROOF'")
    Long findLatestSubmission(Long obligationId);

    @Query(
            "select max(e.sponsorshipEventId) from SponsorshipEvent e where e.sponsorshipObligationId = :obligationId and e.actionCode in ('VERIFY_PROOF','MARK_UNFULFILLED')")
    Long findLatestResolution(Long obligationId);

    @Query(
            "select e from SponsorshipEvent e where e.sponsorshipObligationId in :ids and e.actionCode = 'SUBMIT_PROOF' and e.sponsorshipEventId = (select max(p.sponsorshipEventId) from SponsorshipEvent p where p.sponsorshipObligationId = e.sponsorshipObligationId and p.actionCode = 'SUBMIT_PROOF')")
    List<SponsorshipEvent> findLatestSubmissions(List<Long> ids);

    interface Resolution {
        Long getObligationId();

        Long getEventId();
    }

    @Query(
            "select e.sponsorshipObligationId as obligationId, max(e.sponsorshipEventId) as eventId from SponsorshipEvent e where e.sponsorshipObligationId in :ids and e.actionCode in ('VERIFY_PROOF','MARK_UNFULFILLED') group by e.sponsorshipObligationId")
    List<Resolution> findLatestResolutions(List<Long> ids);
}
