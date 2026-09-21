package semo.back.service.database.pub.entity;

import jakarta.persistence.*;
import lombok.*;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(name = "market_policy")
@Getter
@Setter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class MarketPolicy extends CommonDateEntity {
    @Id
    @Column(name = "club_id")
    private Long clubId;

    @Column(name = "rules_text", nullable = false, length = 3000)
    private String rules;

    @Column(name = "posting_enabled", nullable = false)
    private boolean postingEnabled;

    @Column(name = "revision", nullable = false)
    private Long revision;
}
