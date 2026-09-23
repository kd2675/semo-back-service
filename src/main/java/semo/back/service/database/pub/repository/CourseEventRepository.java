package semo.back.service.database.pub.repository;

import java.util.*;

import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import semo.back.service.database.pub.entity.CourseEvent;

public interface CourseEventRepository extends JpaRepository<CourseEvent, Long> {
    @Query(
            "select e from CourseEvent e where e.cohortId = :id and e.privateEvent = false order by e.eventId desc")
    Slice<CourseEvent> history(Long id, Pageable page);
}
