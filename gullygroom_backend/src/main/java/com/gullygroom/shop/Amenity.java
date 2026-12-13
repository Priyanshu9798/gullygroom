package com.gullygroom.shop;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Getter;

/**
 * Administrator-managed amenity master catalogue entry.
 */
@Getter
@Entity
@Table(name = "amenities")
public class Amenity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "code", nullable = false, unique = true, length = 50)
    private String code;

    @Column(name = "name", nullable = false, length = 80)
    private String name;

    @Column(name = "active", nullable = false)
    private boolean active;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected Amenity() {
        // Required by JPA
    }

    public Amenity(String code, String name, Instant createdAt) {
        this.code = code.trim().toUpperCase();
        this.name = name.trim();
        this.active = true;
        this.createdAt = createdAt;
    }

    public void update(String name, Boolean active) {
        if (name != null && !name.isBlank()) {
            this.name = name.trim();
        }
        if (active != null) {
            this.active = active;
        }
    }
}
