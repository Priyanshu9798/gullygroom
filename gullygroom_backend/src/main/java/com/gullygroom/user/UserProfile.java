package com.gullygroom.user;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Getter;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

/**
 * User display profile and reminder preferences stored in {@code user_profiles}.
 */
@Getter
@Entity
@Table(name = "user_profiles")
@EntityListeners(AuditingEntityListener.class)
public class UserProfile {

    @Id
    @Column(name = "user_id")
    private Long userId;

    @Column(name = "full_name", nullable = false, length = 120)
    private String fullName;

    @Enumerated(EnumType.STRING)
    @Column(name = "reminder_channel", nullable = false, length = 16)
    private ReminderChannel reminderChannel;

    @Column(name = "reminder_lead_minutes", nullable = false)
    private int reminderLeadMinutes;

    @CreatedDate
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @LastModifiedDate
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected UserProfile() {
        // Required by JPA
    }

    public UserProfile(Long userId, String fullName) {
        this.userId = userId;
        this.fullName = fullName;
        this.reminderChannel = ReminderChannel.PUSH;
        this.reminderLeadMinutes = 120;
    }

    public void updateProfile(String fullName, ReminderChannel channel, Integer leadMinutes) {
        if (fullName != null && !fullName.isBlank()) {
            this.fullName = fullName.trim();
        }
        if (channel != null) {
            this.reminderChannel = channel;
        }
        if (leadMinutes != null && leadMinutes > 0) {
            this.reminderLeadMinutes = leadMinutes;
        }
    }
}
