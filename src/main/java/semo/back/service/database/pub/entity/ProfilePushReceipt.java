package semo.back.service.database.pub.entity;

import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(
        name = "profile_push_receipt",
        uniqueConstraints = @UniqueConstraint(columnNames = {"subscription_id", "notification_id"}))
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class ProfilePushReceipt {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long profilePushReceiptId;

    @Column(nullable = false)
    private Long subscriptionId;

    @Column(nullable = false)
    private Long notificationId;
}
