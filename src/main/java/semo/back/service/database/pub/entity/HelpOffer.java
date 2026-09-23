package semo.back.service.database.pub.entity;

import jakarta.persistence.*;
import lombok.*;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(
        name = "help_offer",
        uniqueConstraints =
                @UniqueConstraint(
                        name = "uk_help_offer_member",
                        columnNames = {"help_request_id", "author_profile_id"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class HelpOffer extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "offer_id", nullable = false)
    private Long offerId;

    @Column(name = "help_request_id", nullable = false)
    private Long helpRequestId;

    @Column(name = "author_profile_id", nullable = false)
    private Long authorProfileId;

    @Column(name = "author_name", nullable = false, length = 100)
    private String authorName;

    @Column(name = "body", nullable = false, length = 2000)
    private String body;

    @Column(name = "status_code", nullable = false, length = 20)
    private String statusCode;

    public void apply(String body) {
        this.body = body;
        statusCode = "APPLIED";
    }

    public void transition(String status) {
        statusCode = status;
    }
}
