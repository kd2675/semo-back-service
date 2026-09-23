package semo.back.service.database.pub.repository;

import java.util.*;

import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;

import semo.back.service.database.pub.entity.ManittoParticipant;

public interface ManittoParticipantRepository extends JpaRepository<ManittoParticipant, Long> {
    List<ManittoParticipant> findByManittoIdAndActiveTrueOrderByParticipantId(Long id);

    Optional<ManittoParticipant> findByManittoIdAndProfileId(Long id, Long profileId);

    long countByManittoIdAndActiveTrue(Long id);
}
