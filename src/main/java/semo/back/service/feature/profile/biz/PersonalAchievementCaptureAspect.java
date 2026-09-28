package semo.back.service.feature.profile.biz;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.TreeSet;

import lombok.RequiredArgsConstructor;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import semo.back.service.database.pub.repository.ClubRepository;
import semo.back.service.database.pub.repository.ProfileUserRepository;

@Aspect
@Component
@RequiredArgsConstructor
@Order(Ordered.LOWEST_PRECEDENCE - 10)
public class PersonalAchievementCaptureAspect {
    private final ClubRepository clubs;
    private final ProfileUserRepository profiles;
    private final PersonalAchievementAwardService awards;

    @Around("@annotation(record)")
    public Object capture(ProceedingJoinPoint operation, RecordPersonalAchievements record)
            throws Throwable {
        if (!TransactionSynchronizationManager.isActualTransactionActive()
                || TransactionSynchronizationManager.isCurrentTransactionReadOnly()) {
            throw new IllegalStateException(
                    "Achievement capture must execute inside the activity write transaction");
        }

        // Membership changes lock club -> profile. Capture runs before the service body,
        // so it must acquire the club first too, before locking any achievement owners.
        // Club creation has no existing club ID and keeps its actor-only capture path.
        Object[] args = operation.getArgs();
        if (args.length > 0 && args[0] instanceof Long clubId) {
            clubs.findForUpdate(clubId);
        }

        var owners = resolveOwners(args, record);
        var locked = awards.lockOwners(owners);
        var metrics = EnumSet.copyOf(Arrays.asList(record.value()));

        // Preserve a milestone reached by elapsed time before its source is edited/deleted.
        // A rejected or rolled-back activity rolls these inserts back as well.
        awards.captureLocked(locked, metrics);

        Object result = operation.proceed();
        var after = resolveOwners(operation.getArgs(), record);

        after.removeAll(locked);

        if (!after.isEmpty()) {
            locked.addAll(awards.lockOwners(after));
        } // Newly initialized profile / membership.
        awards.captureLocked(locked, metrics);

        return result;
    }

    private TreeSet<Long> resolveOwners(Object[] args, RecordPersonalAchievements record) {
        var owners = new TreeSet<Long>();
        Long clubId = args.length > 0 && args[0] instanceof Long id ? id : null;
        String userKey =
                Arrays.stream(args)
                        .filter(String.class::isInstance)
                        .map(String.class::cast)
                        .findFirst()
                        .orElse(null);

        if (record.scope() == RecordPersonalAchievements.Scope.ACTOR) {
            if (userKey != null) {
                profiles.findByUserKey(userKey).ifPresent(p -> owners.add(p.getProfileId()));
            }
        } else if (clubId != null) {
            Long target =
                    args.length > record.targetArgument()
                                    && args[record.targetArgument()] instanceof Long id
                            ? id
                            : null;

            switch (record.scope()) {
                case CLUB -> owners.addAll(profiles.findAchievementOwnersByClubId(clubId));
                case CLUB_PROFILE ->
                        profiles.findAchievementOwnerByClubProfile(clubId, target)
                                .ifPresent(owners::add);
                case JOIN_REQUEST ->
                        profiles.findAchievementOwnerByJoinRequest(clubId, target)
                                .ifPresent(owners::add);
                case MEMBERSHIP ->
                        profiles.findAchievementOwnerByMembership(clubId, target)
                                .ifPresent(owners::add);
                default -> {}
            }
        }

        return owners;
    }
}
