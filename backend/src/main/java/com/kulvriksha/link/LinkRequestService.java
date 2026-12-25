package com.kulvriksha.link;

import com.kulvriksha.admin.AdminService;
import com.kulvriksha.audit.AuditService;
import com.kulvriksha.common.ApiException;
import com.kulvriksha.person.*;
import com.kulvriksha.user.UserPrincipal;
import com.kulvriksha.user.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;

@Service
@RequiredArgsConstructor
public class LinkRequestService {
    private final LinkRequestRepository repo;
    private final PersonRepository persons;
    private final UserRepository users;
    private final PermissionService perms;
    private final FamilyLinker linker;
    private final AdminService admin;
    private final AuditService audit;

    public record LinkRequestDto(Long id, String requesterName, Long anchorPersonId, String anchorName,
                                 Long targetPersonId, String targetName, Relation relation, LinkStatus status,
                                 String proposedName, Instant createdAt, boolean outgoing, boolean canResolve) {}

    private String personName(Long id) {
        return id == null ? "Unknown" : persons.findById(id).map(Person::fullName).orElse("Deleted person");
    }

    private String userName(Long userId) {
        return users.findById(userId).map(u -> u.getPersonId() == null ? "A new member" : personName(u.getPersonId()))
                .orElse("Unknown");
    }

    boolean canResolve(UserPrincipal u, LinkRequest r) {
        if (r.getStatus() != LinkStatus.PENDING) return false;
        if (u.isAdmin()) return true;
        if (u.id().equals(r.getRequesterId())) return false;
        return persons.findById(r.getTargetPersonId()).map(t -> perms.canEdit(u, t)).orElse(false);
    }

    private LinkRequestDto toDto(UserPrincipal u, LinkRequest r) {
        return new LinkRequestDto(r.getId(), userName(r.getRequesterId()), r.getAnchorPersonId(),
                personName(r.getAnchorPersonId()), r.getTargetPersonId(), personName(r.getTargetPersonId()),
                r.getRelation(), r.getStatus(), r.getMessage(), r.getCreatedAt(),
                u.id().equals(r.getRequesterId()), canResolve(u, r));
    }

    @Transactional(readOnly = true)
    public List<LinkRequestDto> list(UserPrincipal u) {
        Map<Long, LinkRequest> out = new LinkedHashMap<>();
        if (u.isAdmin()) {
            repo.findAllByOrderByCreatedAtDesc().forEach(r -> out.put(r.getId(), r));
        } else {
            repo.findByStatusOrderByCreatedAtDesc(LinkStatus.PENDING).stream()
                    .filter(r -> canResolve(u, r)).forEach(r -> out.put(r.getId(), r));
            repo.findByRequesterIdOrderByCreatedAtDesc(u.id()).forEach(r -> out.put(r.getId(), r));
        }
        return out.values().stream().map(r -> toDto(u, r)).toList();
    }

    @Transactional
    public LinkRequestDto resolve(UserPrincipal u, Long id, boolean approve) {
        LinkRequest r = repo.findById(id).orElseThrow(() -> ApiException.notFound("Request"));
        if (!canResolve(u, r)) throw ApiException.forbidden("You cannot respond to this request");
        if (approve && r.getRelation() == Relation.SAME) {
            Long card = r.getAnchorPersonId();
            r.setAnchorPersonId(r.getTargetPersonId()); // the card disappears in the merge
            repo.saveAndFlush(r);
            admin.merge(u, new AdminService.MergeRequest(r.getTargetPersonId(), card));
        } else if (approve) {
            linker.connect(r.getAnchorPersonId(), r.getTargetPersonId(), r.getRelation(), r.getOtherParentId(), u.id());
        }
        r.setStatus(approve ? LinkStatus.APPROVED : LinkStatus.REJECTED);
        r.setResolvedBy(u.id());
        r.setResolvedAt(Instant.now());
        repo.save(r);
        audit.log(u.id(), approve ? "LINK_APPROVE" : "LINK_REJECT", "LINK_REQUEST", id, null);
        return toDto(u, r);
    }

    public long pendingCount(UserPrincipal u) {
        return repo.findByStatusOrderByCreatedAtDesc(LinkStatus.PENDING).stream().filter(r -> canResolve(u, r)).count();
    }
}
