package com.kulvriksha.link;

import com.kulvriksha.person.Relation;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "link_request")
@Getter
@Setter
public class LinkRequest {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long requesterId;
    /** person in the requester's tree */
    private Long anchorPersonId;
    /** existing person (found by phone) outside the requester's tree */
    private Long targetPersonId;
    /** target is anchor's ... */
    @Enumerated(EnumType.STRING)
    private Relation relation;
    private Long otherParentId;
    @Enumerated(EnumType.STRING)
    private LinkStatus status = LinkStatus.PENDING;
    private String message;
    private Instant createdAt = Instant.now();
    private Long resolvedBy;
    private Instant resolvedAt;
}
