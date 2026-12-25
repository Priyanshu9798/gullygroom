package com.gullygroom.auth.mfa;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "admin_allowlist")
@Getter
@Setter
@NoArgsConstructor
public class AdminAllowlistEntry {

    @Id
    @Column(name = "email", length = 255)
    private String email;

    @Column(name = "added_by_user_id")
    private Long addedByUserId;

    @Column(name = "active", nullable = false)
    private boolean active = true;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();
}
