package semo.back.service.database.pub.repository;

import java.util.*;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;
import semo.back.service.database.pub.entity.MarketPolicy;

public interface MarketPolicyRepository extends JpaRepository<MarketPolicy, Long> {

}
