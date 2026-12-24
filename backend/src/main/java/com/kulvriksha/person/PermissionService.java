package com.kulvriksha.person;

import com.kulvriksha.common.ApiException;
import com.kulvriksha.user.Role;
import com.kulvriksha.user.User;
import com.kulvriksha.user.UserPrincipal;
import com.kulvriksha.user.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.stream.Collectors;

/**
 * Central authorisation rules (RBAC role + ABAC attributes: self, creator, claim, grant, family membership).
 */
@Service
@RequiredArgsConstructor
public class PermissionService {
    static final int MAX_FAMILY = 10_000;

    private final RelationshipRepository relationships;
    private final UserRepository users;
    private final PersonGrantRepository grants;

    /** All person ids connected to root via parent/spouse edges (root's whole family). */
    public Set<Long> family(Long rootId) {
        Set<Long> seen = new LinkedHashSet<>();
        if (rootId == null) return seen;
        seen.add(rootId);
        List<Long> frontier = List.of(rootId);
        while (!frontier.isEmpty() && seen.size() < MAX_FAMILY) {
            List<Long> next = new ArrayList<>();
            for (Relationship r : relationships.findTouching(frontier)) {
                if (seen.add(r.getFromId())) next.add(r.getFromId());
                if (seen.add(r.getToId())) next.add(r.getToId());
            }
            frontier = next;
        }
        return seen;
    }

    public boolean canView(UserPrincipal u, Long personId) {
        if (u.isAdmin()) return true;
        return u.personId() != null && family(u.personId()).contains(personId);
    }

    public void requireView(UserPrincipal u, Long personId) {
        if (!canView(u, personId)) throw ApiException.forbidden("This person is not part of your family tree");
    }

    public boolean canEdit(UserPrincipal u, Person p) {
        return editable(u, List.of(p), null).contains(p.getId());
    }

    public void requireEdit(UserPrincipal u, Person p) {
        if (!canEdit(u, p)) throw ApiException.forbidden("You are not allowed to edit " + p.fullName());
    }

    /**
     * Bulk version used by the tree endpoint. {@code userFamily} may be passed in when already computed.
     */
    public Set<Long> editable(UserPrincipal u, Collection<Person> persons, Set<Long> userFamily) {
        Set<Long> result = new HashSet<>();
        if (persons.isEmpty()) return result;
        if (u.isAdmin()) {
            persons.forEach(p -> result.add(p.getId()));
            return result;
        }
        List<Long> ids = persons.stream().map(Person::getId).toList();
        Map<Long, Long> claimedBy = users.findByPersonIdIn(ids).stream()
                .collect(Collectors.toMap(User::getPersonId, User::getId));
        Set<Long> granted = grants.findByUserId(u.id()).stream().map(PersonGrant::getPersonId).collect(Collectors.toSet());
        Set<Long> fam = null;
        for (Person p : persons) {
            if (p.getId().equals(u.personId())) { result.add(p.getId()); continue; }
            if (u.role() == Role.VIEWER) continue;
            if (granted.contains(p.getId())) { result.add(p.getId()); continue; }
            Long claimer = claimedBy.get(p.getId());
            if (claimer != null) continue; // a member who owns their profile edits it themselves
            if (u.id().equals(p.getCreatedBy())) { result.add(p.getId()); continue; }
            if (u.role() == Role.EDITOR) {
                if (fam == null) fam = userFamily != null ? userFamily : family(u.personId());
                if (fam.contains(p.getId())) result.add(p.getId());
            }
        }
        return result;
    }

    public boolean isClaimed(Long personId) {
        return users.findByPersonId(personId).isPresent();
    }

    public boolean canDelete(UserPrincipal u, Person p) {
        if (p.getId().equals(u.personId())) return false;
        if (u.isAdmin()) return true;
        if (u.role() == Role.VIEWER) return false;
        return u.id().equals(p.getCreatedBy()) && !isClaimed(p.getId());
    }
}
