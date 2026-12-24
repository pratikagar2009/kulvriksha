package com.kulvriksha.photo;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.util.HashSet;
import java.util.Set;

@Entity
@Table(name = "photo")
@Getter
@Setter
public class Photo {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long personId;
    private Long uploaderId;
    private String storageKey;
    private String contentType;
    private long sizeBytes;
    private String caption;
    @Enumerated(EnumType.STRING)
    private Visibility visibility = Visibility.FAMILY;
    private Instant createdAt = Instant.now();

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "photo_access", joinColumns = @JoinColumn(name = "photo_id"))
    @Column(name = "person_id")
    private Set<Long> allowedPersonIds = new HashSet<>();
}
