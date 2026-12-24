package com.kulvriksha.link;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface LinkRequestRepository extends JpaRepository<LinkRequest, Long> {
    List<LinkRequest> findByStatusOrderByCreatedAtDesc(LinkStatus status);

    List<LinkRequest> findByRequesterIdOrderByCreatedAtDesc(Long requesterId);

    List<LinkRequest> findAllByOrderByCreatedAtDesc();

    boolean existsByAnchorPersonIdAndTargetPersonIdAndStatus(Long anchor, Long target, LinkStatus status);
}
