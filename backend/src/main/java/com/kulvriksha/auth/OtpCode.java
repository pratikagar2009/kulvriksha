package com.kulvriksha.auth;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "otp_code")
@Getter
@Setter
public class OtpCode {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String phone;
    private String codeHash;
    private Instant expiresAt;
    private int attempts;
    private boolean consumed;
    private String ip;
    private Instant createdAt = Instant.now();
}
