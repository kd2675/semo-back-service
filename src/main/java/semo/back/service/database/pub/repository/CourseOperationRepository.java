package semo.back.service.database.pub.repository;

import java.util.*;

import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import semo.back.service.database.pub.entity.CourseOperation;

public interface CourseOperationRepository extends JpaRepository<CourseOperation, Long> {
    Optional<CourseOperation> findByClubIdAndRequestKey(Long clubId, String requestKey);
}
