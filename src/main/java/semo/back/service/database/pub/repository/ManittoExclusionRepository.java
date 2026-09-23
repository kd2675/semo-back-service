package semo.back.service.database.pub.repository;

import java.util.*;

import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;

import semo.back.service.database.pub.entity.ManittoExclusion;

public interface ManittoExclusionRepository extends JpaRepository<ManittoExclusion, Long> {
    List<ManittoExclusion> findByManittoIdOrderByExclusionId(Long id);

    void deleteByManittoId(Long id);
}
