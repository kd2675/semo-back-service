package semo.back.service.database.pub.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import semo.back.service.database.pub.entity.ClubPublicNumber;

public interface ClubPublicNumberRepository extends JpaRepository<ClubPublicNumber, Long> {
    Optional<ClubPublicNumber> findByPublicNumber(String publicNumber);

    /**
     * 중복 번호나 이미 발급된 모임을 변경하지 않고 새 번호만 예약한다.
     *
     * 처리 규칙: 유일 제약 충돌을 예외로 만들지 않아 같은 생성 트랜잭션에서 재발급할 수 있다.
     * 영향 행 수는 JDBC 설정마다 달라질 수 있으므로 호출자는 모임에 저장된 번호로 성공을 판정한다.
     */
    @Modifying(flushAutomatically = true)
    @Query(
            value =
                    "INSERT INTO club_public_number (club_id, public_number) VALUES (:clubId, :publicNumber)"
                            + " ON DUPLICATE KEY UPDATE club_id=club_id",
            nativeQuery = true)
    int reserve(Long clubId, String publicNumber);
}
