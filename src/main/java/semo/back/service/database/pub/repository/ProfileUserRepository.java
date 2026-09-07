package semo.back.service.database.pub.repository;

import java.util.Optional;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import semo.back.service.database.pub.entity.ProfileUser;

public interface ProfileUserRepository extends JpaRepository<ProfileUser, Long> {
    Optional<ProfileUser> findByUserKey(String userKey);

    /** Serializes account-owned preset writes, including duplicate names and the preset limit. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from ProfileUser p where p.userKey = :userKey")
    Optional<ProfileUser> findForUpdateByUserKey(@Param("userKey") String userKey);
}
