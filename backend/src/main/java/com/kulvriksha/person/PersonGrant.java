package com.kulvriksha.person;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "person_grant")
@Getter
@Setter
public class PersonGrant {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long personId;
    private Long userId;
    private Long grantedBy;
    private Instant createdAt = Instant.now();
}
