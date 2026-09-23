package semo.back.service.database.pub.repository;

import java.util.Optional;

import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.JpaRepository;

import semo.back.service.database.pub.entity.WheelEvent;

public interface WheelEventRepository extends JpaRepository<WheelEvent, Long> {
    Optional<WheelEvent> findByWheelIdAndRequestKey(Long wheelId, String requestKey);

    Slice<WheelEvent> findByWheelIdAndEventTypeOrderByEventIdDesc(
            Long wheelId, String eventType, Pageable page);
}
