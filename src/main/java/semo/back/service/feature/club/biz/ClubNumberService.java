package semo.back.service.feature.club.biz;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import semo.back.service.database.pub.entity.ClubPublicNumber;
import semo.back.service.database.pub.repository.ClubPublicNumberRepository;

@Service
@RequiredArgsConstructor
@Transactional(transactionManager = "pubTransactionManager", readOnly = true)
public class ClubNumberService {
    private static final int MAX_ATTEMPTS = 32;

    private final ClubPublicNumberRepository numbers;
    private final ClubNumberGenerator generator;

    /**
     * 모임 생성 트랜잭션 안에서 변경되지 않는 공유 번호를 발급한다.
     *
     * 처리 규칙: DB 유일 제약으로 동시 발급을 조정하고 충돌한 후보만 다시 뽑는다.
     * 재시도 한도에 도달하면 모임 생성도 함께 롤백해 번호 없는 모임이 남지 않게 한다.
     */
    @Transactional(
            transactionManager = "pubTransactionManager",
            propagation = Propagation.MANDATORY)
    public String assign(Long clubId) {
        var existing = numbers.findById(clubId);

        if (existing.isPresent()) {
            return existing.get().getPublicNumber();
        }

        for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
            numbers.reserve(clubId, generator.next());

            var assigned = numbers.findById(clubId);

            if (assigned.isPresent()) {
                return assigned.get().getPublicNumber();
            }
        }

        throw new IllegalStateException("모임 번호 발급 재시도 한도 초과: clubId=" + clubId);
    }

    public String get(Long clubId) {
        return numbers.findById(clubId).map(ClubPublicNumber::getPublicNumber).orElse(null);
    }

    public Map<Long, String> getAll(List<Long> clubIds) {
        return numbers.findAllById(clubIds).stream()
                .collect(
                        Collectors.toMap(
                                ClubPublicNumber::getClubId, ClubPublicNumber::getPublicNumber));
    }

    /**
     * 표시용 공백만 제거하고 번호를 문자열 그대로 검증한다.
     *
     * 처리 규칙: 정확한 16자리만 받으며 내부 ID로 변환하지 않고 앞자리 0을 보존한다.
     */
    public static String normalize(String value) {
        if (value == null || value.length() > 100) {
            return null;
        }

        String digits = value.replaceAll("(?U)\\s", "");

        return digits.matches("[0-9]{16}") && !digits.equals("0000000000000000") ? digits : null;
    }
}
