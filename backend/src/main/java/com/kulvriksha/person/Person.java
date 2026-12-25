package com.kulvriksha.person;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;

@Entity
@Table(name = "person")
@Getter
@Setter
public class Person {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String firstName;
    private String lastName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Gender gender = Gender.OTHER;

    /** null = unknown */
    private Boolean living;
    private LocalDate birthDate;
    private LocalDate deathDate;

    @Column(unique = true)
    private String phone;

    /** Lower case. The Google account this relative can sign in with. */
    @Column(unique = true)
    private String email;

    private String profession;
    private String education;
    private String hobbies;
    private String city;
    private String bio;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb", nullable = false)
    private Map<String, String> details = new LinkedHashMap<>();

    private boolean placeholder;

    /** Storage key and content type of the profile picture, if there is one. */
    private String avatarKey;
    private String avatarType;

    /** Changes with each new picture, so browsers can keep the old address cached. */
    public String avatarUrl() {
        return avatarKey == null ? null : "/api/persons/" + id + "/avatar?v=" + Integer.toHexString(avatarKey.hashCode());
    }

    private Long createdBy;
    private Instant createdAt = Instant.now();
    private Instant updatedAt = Instant.now();

    @Version
    private long version;

    public String fullName() {
        return lastName == null || lastName.isBlank() ? firstName : firstName + " " + lastName;
    }

    @PreUpdate
    void touch() {
        updatedAt = Instant.now();
    }
}
