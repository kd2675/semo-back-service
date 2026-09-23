package semo.back.service.feature.club.biz;

import java.security.SecureRandom;

import org.springframework.stereotype.Component;

@Component
public class ClubNumberGenerator {
    private final SecureRandom random = new SecureRandom();

    /**
     * 공유용 16자리 모임 번호 후보를 생성한다.
     *
     * 처리 규칙: 각 자리를 독립적으로 추출하고 앞자리 0을 보존한다. 번호의 유일성은 DB에서 보장한다.
     */
    public String next() {
        StringBuilder digits = new StringBuilder(16);

        do {
            digits.setLength(0);

            for (int i = 0; i < 16; i++) {
                digits.append(random.nextInt(10));
            }
        } while (digits.toString().equals("0000000000000000"));

        return digits.toString();
    }
}
