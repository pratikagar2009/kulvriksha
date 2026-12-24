package com.kulvriksha.user;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "app_user")
@Getter
@Setter
public class User {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Set for phone sign-in, null for Google sign-in. */
    private String phone;

    /** Verified by Google, lower case. */
    private String email;

    /** Google's permanent account id. */
    private String googleSub;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Role role = Role.MEMBER;

    @Column(name = "person_id")
    private Long personId;

    private boolean active = true;

    private Instant createdAt = Instant.now();

    private Instant lastLoginAt;

    /** What this member signs in with, for display. */
    public String login() {
        return email != null ? email : phone;
    }
}
