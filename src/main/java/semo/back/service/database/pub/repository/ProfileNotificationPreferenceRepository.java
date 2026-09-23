package semo.back.service.database.pub.repository;

import java.util.Collection;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import semo.back.service.database.pub.entity.ProfileNotificationPreference;

public interface ProfileNotificationPreferenceRepository
        extends JpaRepository<ProfileNotificationPreference, Long> {
    Optional<ProfileNotificationPreference> findByProfileIdAndScopeClubId(
            Long profileId, Long scopeClubId);

    boolean existsByProfileIdAndScopeClubIdInAndEnabledFalse(
            Long profileId, Collection<Long> scopeClubIds);
}
