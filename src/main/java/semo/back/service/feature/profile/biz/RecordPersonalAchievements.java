package semo.back.service.feature.profile.biz;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import semo.back.service.feature.profile.biz.PersonalAchievementCatalog.Metric;

/** Attach to a writable service transaction that can create, correct, or delete qualifying activity. */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface RecordPersonalAchievements {
    Metric[] value();

    Scope scope() default Scope.CLUB;

    int targetArgument() default 1;

    enum Scope {
        CLUB,
        ACTOR,
        CLUB_PROFILE,
        JOIN_REQUEST,
        MEMBERSHIP
    }
}
