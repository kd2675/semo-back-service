package semo.back.service.database.pub.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "club_public_number")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ClubPublicNumber {
    @Id
    @Column(name = "club_id")
    private Long clubId;

    @Column(name = "public_number", nullable = false, unique = true, length = 16, updatable = false)
    private String publicNumber;
}
