package semo.back.service.database.pub.repository;

import java.util.*;

import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;

import semo.back.service.database.pub.entity.QaEvent;

public interface QaEventRepository extends JpaRepository<QaEvent, Long> {
    Optional<QaEvent> findByQuestionIdAndRequestKey(Long questionId, String requestKey);

    Slice<QaEvent> findByQuestionIdOrderByEventIdDesc(Long questionId, Pageable page);
}
