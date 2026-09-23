package semo.back.service.database.pub.entity;

import java.time.LocalDate;

import jakarta.persistence.*;
import lombok.*;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(
        name = "help_request",
        uniqueConstraints =
                @UniqueConstraint(
                        name = "uk_help_request_create",
                        columnNames = {"club_id", "author_profile_id", "request_key"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class HelpRequest extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "help_request_id", nullable = false)
    private Long helpRequestId;

    @Column(name = "club_id", nullable = false)
    private Long clubId;

    @Column(name = "author_profile_id", nullable = false)
    private Long authorProfileId;

    @Column(name = "author_name", nullable = false, length = 100)
    private String authorName;

    @Column(name = "title", nullable = false, length = 200)
    private String title;

    @Column(name = "body", nullable = false, length = 5000)
    private String body;

    @Column(name = "location", nullable = false, length = 200)
    private String location;

    @Column(name = "help_date", nullable = true)
    private LocalDate helpDate;

    @Column(name = "status_code", nullable = false, length = 30)
    private String statusCode;

    @Column(name = "selected_offer_id", nullable = true)
    private Long selectedOfferId;

    @Column(name = "offers_started", nullable = false)
    private boolean offersStarted;

    @Column(name = "revision", nullable = false)
    private Long revision;

    @Column(name = "request_key", nullable = false, length = 36)
    private String requestKey;

    @Column(name = "request_hash", nullable = false, length = 64)
    private String requestHash;

    public void edit(String title, String body, String location, LocalDate helpDate) {
        this.title = title;
        this.body = body;
        this.location = location;
        this.helpDate = helpDate;
    }

    public void offered() {
        offersStarted = true;
    }

    public void select(Long offerId) {
        selectedOfferId = offerId;
        statusCode = "MATCHED";
    }

    public void reopen() {
        selectedOfferId = null;
        statusCode = "OPEN";
    }

    public void transition(String status) {
        statusCode = status;
    }

    public void touch() {
        revision++;
    }
}
