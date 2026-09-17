package semo.back.service.database.pub.repository;

import java.util.*;

import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;

import semo.back.service.database.pub.entity.GuestSetting;

public interface GuestSettingRepository extends JpaRepository<GuestSetting, Long> {}
