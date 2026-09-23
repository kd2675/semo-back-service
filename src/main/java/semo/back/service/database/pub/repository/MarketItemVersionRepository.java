package semo.back.service.database.pub.repository;

import java.util.*;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;

import semo.back.service.database.pub.entity.MarketItemVersion;

public interface MarketItemVersionRepository extends JpaRepository<MarketItemVersion, Long> {
    Optional<MarketItemVersion> findByItemIdAndContentVersion(Long id, Long version);

    Slice<MarketItemVersion> findByItemIdOrderByContentVersionDesc(Long id, Pageable page);
}
