package com.kulvriksha.person;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "relationship")
@Getter
@Setter
@NoArgsConstructor
public class Relationship {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private RelType type;

    @Column(name = "from_id", nullable = false)
    private Long fromId;

    @Column(name = "to_id", nullable = false)
    private Long toId;

    private Long createdBy;
    private Instant createdAt = Instant.now();

    public Relationship(RelType type, Long fromId, Long toId, Long createdBy) {
        this.type = type;
        this.fromId = fromId;
        this.toId = toId;
        this.createdBy = createdBy;
    }

    public Long other(Long personId) {
        return personId.equals(fromId) ? toId : fromId;
    }
}
