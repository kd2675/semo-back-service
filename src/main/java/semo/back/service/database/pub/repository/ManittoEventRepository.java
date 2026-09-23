package semo.back.service.database.pub.repository;

import java.util.*;

import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;

import semo.back.service.database.pub.entity.ManittoEvent;

public interface ManittoEventRepository extends JpaRepository<ManittoEvent, Long> {
    Optional<ManittoEvent> findByManittoIdAndRequestKey(Long id, String key);

    Slice<ManittoEvent> findByManittoIdAndEventTypeInOrderByEventIdDesc(
            Long id, Collection<String> types, Pageable page);
}
