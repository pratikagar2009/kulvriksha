package com.kulvriksha.admin;

import com.kulvriksha.audit.AuditLog;
import com.kulvriksha.audit.AuditRepository;
import com.kulvriksha.audit.AuditService;
import com.kulvriksha.common.ApiException;
import com.kulvriksha.person.*;
import com.kulvriksha.photo.PhotoRepository;
import com.kulvriksha.photo.PhotoService;
import com.kulvriksha.user.*;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;

@Service
@RequiredArgsConstructor
public class AdminService {
    private final UserRepository users;
    private final PersonRepository persons;
    private final PersonGrantRepository grants;
    private final RelationshipRepository rels;
    private final PhotoRepository photos;
    private final PhotoService photoService;
    private final AuditRepository auditRepo;
    private final AuditService audit;
    private final EntityManager em;

    public record UserRow(Long id, String login, Role role, boolean active, Long personId, String personName,
                          Instant createdAt, Instant lastLoginAt) {}

    public record UserUpdate(Role role, Boolean active) {}

    public record GrantRow(Long personId, String personName, Long userId, String userName, String userLogin, Instant createdAt) {}

    public record GrantRequest(Long personId, Long userId) {}

    public record PersonRow(Long id, String name, Gender gender, Boolean living, String email, String phone, boolean claimed,
                            boolean placeholder, Instant createdAt) {}

    public record MergeRequest(Long keepId, Long mergeId) {}

    public record AuditRow(Long id, String actor, String action, String entityType, Long entityId, String details, Instant createdAt) {}

    private String nameOfUser(User u) {
        return u.getPersonId() == null ? "(not set up)" : persons.findById(u.getPersonId()).map(Person::fullName).orElse("?");
    }

    @Transactional(readOnly = true)
    public List<UserRow> users() {
        return users.findAll(Sort.by("createdAt")).stream().map(u -> new UserRow(u.getId(), u.login(), u.getRole(),
                u.isActive(), u.getPersonId(), nameOfUser(u), u.getCreatedAt(), u.getLastLoginAt())).toList();
    }

    @Transactional
    public UserRow updateUser(UserPrincipal actor, Long id, UserUpdate in) {
        User u = users.findById(id).orElseThrow(() -> ApiException.notFound("User"));
        boolean losingAdmin = u.getRole() == Role.ADMIN
                && ((in.role() != null && in.role() != Role.ADMIN) || Boolean.FALSE.equals(in.active()));
        if (losingAdmin && users.countByRoleAndActiveTrue(Role.ADMIN) <= 1)
            throw ApiException.conflict("LAST_ADMIN", "There must be at least one active admin");
        if (u.getId().equals(actor.id()) && Boolean.FALSE.equals(in.active()))
            throw ApiException.badRequest("You cannot deactivate yourself");
        if (in.role() != null) u.setRole(in.role());
        if (in.active() != null) u.setActive(in.active());
        users.save(u);
        audit.log(actor.id(), "USER_UPDATE", "USER", id, "role=" + u.getRole() + " active=" + u.isActive());
        return new UserRow(u.getId(), u.login(), u.getRole(), u.isActive(), u.getPersonId(), nameOfUser(u),
                u.getCreatedAt(), u.getLastLoginAt());
    }

    @Transactional(readOnly = true)
    public List<GrantRow> grants() {
        return grants.findAll(Sort.by("createdAt")).stream().map(g -> {
            User u = users.findById(g.getUserId()).orElse(null);
            return new GrantRow(g.getPersonId(), persons.findById(g.getPersonId()).map(Person::fullName).orElse("?"),
                    g.getUserId(), u == null ? "?" : nameOfUser(u), u == null ? "" : u.login(), g.getCreatedAt());
        }).toList();
    }

    @Transactional
    public void addGrant(UserPrincipal actor, GrantRequest in) {
        if (in.personId() == null || in.userId() == null) throw ApiException.badRequest("personId and userId are required");
        persons.findById(in.personId()).orElseThrow(() -> ApiException.notFound("Person"));
        users.findById(in.userId()).orElseThrow(() -> ApiException.notFound("User"));
        if (grants.existsByPersonIdAndUserId(in.personId(), in.userId())) return;
        PersonGrant g = new PersonGrant();
        g.setPersonId(in.personId());
        g.setUserId(in.userId());
        g.setGrantedBy(actor.id());
        grants.save(g);
        audit.log(actor.id(), "GRANT_ADD", "PERSON", in.personId(), "user " + in.userId());
    }

    @Transactional
    public void removeGrant(UserPrincipal actor, Long personId, Long userId) {
        grants.findByPersonIdAndUserId(personId, userId).ifPresent(grants::delete);
        audit.log(actor.id(), "GRANT_REMOVE", "PERSON", personId, "user " + userId);
    }

    @Transactional(readOnly = true)
    public List<PersonRow> persons(String q) {
        List<Person> list = (q == null || q.isBlank())
                ? persons.findAll(PageRequest.of(0, 200, Sort.by(Sort.Direction.DESC, "createdAt"))).getContent()
                : persons.searchAll(q.trim().toLowerCase(), PageRequest.of(0, 200));
        Set<Long> claimed = new HashSet<>();
        users.findByPersonIdIn(list.stream().map(Person::getId).toList()).forEach(u -> claimed.add(u.getPersonId()));
        return list.stream().map(p -> new PersonRow(p.getId(), p.fullName(), p.getGender(), p.getLiving(), p.getEmail(), p.getPhone(),
                claimed.contains(p.getId()), p.isPlaceholder(), p.getCreatedAt())).toList();
    }

    /** Merge a duplicate record into the one to keep: relationships, photos, grants and claims move over. */
    @Transactional
    public void merge(UserPrincipal actor, MergeRequest in) {
        if (in.keepId() == null || in.mergeId() == null || in.keepId().equals(in.mergeId()))
            throw ApiException.badRequest("Choose two different people");
        Person keep = persons.findById(in.keepId()).orElseThrow(() -> ApiException.notFound("Person to keep"));
        Person dup = persons.findById(in.mergeId()).orElseThrow(() -> ApiException.notFound("Person to merge"));
        Optional<User> keepUser = users.findByPersonId(keep.getId());
        Optional<User> dupUser = users.findByPersonId(dup.getId());
        if (keepUser.isPresent() && dupUser.isPresent())
            throw ApiException.conflict("BOTH_CLAIMED", "Both records belong to different logged-in members; they can't be merged");
        if (rels.findTouching(List.of(keep.getId(), dup.getId())).stream()
                .filter(r -> r.getType() == RelType.PARENT && (r.getToId().equals(keep.getId()) || r.getToId().equals(dup.getId())))
                .map(Relationship::getFromId).distinct().count() > 2)
            throw ApiException.conflict("PARENTS_DIFFER",
                    "Both cards already have parents recorded. An admin needs to merge the duplicate parents first (Admin, People).");
        dupUser.ifPresent(u -> { u.setPersonId(null); users.saveAndFlush(u); });

        Long k = keep.getId(), m = dup.getId();
        for (Relationship r : rels.findTouching(List.of(m))) {
            Long from = r.getFromId().equals(m) ? k : r.getFromId();
            Long to = r.getToId().equals(m) ? k : r.getToId();
            rels.delete(r);
            rels.flush();
            if (from.equals(to)) continue;
            if (r.getType() == RelType.SPOUSE) { Long lo = Math.min(from, to); to = Math.max(from, to); from = lo; }
            if (!rels.existsByTypeAndFromIdAndToId(r.getType(), from, to))
                rels.saveAndFlush(new Relationship(r.getType(), from, to, r.getCreatedBy()));
        }
        photos.movePhotos(m, k);
        em.createNativeQuery("""
                update photo_access set person_id = :k where person_id = :m
                and not exists (select 1 from photo_access x where x.photo_id = photo_access.photo_id and x.person_id = :k)""")
                .setParameter("k", k).setParameter("m", m).executeUpdate();
        em.createNativeQuery("""
                update person_grant set person_id = :k where person_id = :m
                and not exists (select 1 from person_grant x where x.user_id = person_grant.user_id and x.person_id = :k)""")
                .setParameter("k", k).setParameter("m", m).executeUpdate();
        em.createNativeQuery("update link_request set anchor_person_id = :k where anchor_person_id = :m")
                .setParameter("k", k).setParameter("m", m).executeUpdate();
        em.createNativeQuery("update link_request set target_person_id = :k where target_person_id = :m")
                .setParameter("k", k).setParameter("m", m).executeUpdate();

        String dupPhone = dup.getPhone(), dupEmail = dup.getEmail();
        fillBlank(keep, dup);
        photoService.mergeAvatar(keep, dup);
        dup.setPhone(null);
        dup.setEmail(null);
        persons.saveAndFlush(dup);
        if (keep.getPhone() == null && dupPhone != null) keep.setPhone(dupPhone);
        // The joined member's own email must win, since it is what they sign in with.
        if (dupEmail != null && (keep.getEmail() == null || dupUser.isPresent())) keep.setEmail(dupEmail);
        persons.delete(dup);
        persons.flush();
        persons.save(keep);
        dupUser.ifPresent(u -> { u.setPersonId(k); users.save(u); });
        audit.log(actor.id(), "PERSON_MERGE", "PERSON", k, "merged " + m + " (" + dup.fullName() + ")");
    }

    private static void fillBlank(Person keep, Person dup) {
        if (keep.getLastName() == null) keep.setLastName(dup.getLastName());
        if (keep.getLiving() == null) keep.setLiving(dup.getLiving());
        if (keep.getBirthDate() == null) keep.setBirthDate(dup.getBirthDate());
        if (keep.getDeathDate() == null) keep.setDeathDate(dup.getDeathDate());
        if (keep.getProfession() == null) keep.setProfession(dup.getProfession());
        if (keep.getEducation() == null) keep.setEducation(dup.getEducation());
        if (keep.getHobbies() == null) keep.setHobbies(dup.getHobbies());
        if (keep.getCity() == null) keep.setCity(dup.getCity());
        if (keep.getBio() == null) keep.setBio(dup.getBio());
        dup.getDetails().forEach(keep.getDetails()::putIfAbsent);
        if (keep.isPlaceholder() && !dup.isPlaceholder()) {
            keep.setFirstName(dup.getFirstName());
            keep.setGender(dup.getGender());
            keep.setPlaceholder(false);
        }
    }

    @Transactional(readOnly = true)
    public List<AuditRow> audit() {
        Map<Long, String> names = new HashMap<>();
        return auditRepo.findAllByOrderByCreatedAtDesc(PageRequest.of(0, 300)).stream().map((AuditLog a) -> {
            String actor = a.getActorId() == null ? "system" : names.computeIfAbsent(a.getActorId(),
                    id -> users.findById(id).map(this::nameOfUser).orElse("#" + id));
            return new AuditRow(a.getId(), actor, a.getAction(), a.getEntityType(), a.getEntityId(), a.getDetails(), a.getCreatedAt());
        }).toList();
    }
}
