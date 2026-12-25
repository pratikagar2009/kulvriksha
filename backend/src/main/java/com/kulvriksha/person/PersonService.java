package com.kulvriksha.person;

import com.kulvriksha.audit.AuditService;
import com.kulvriksha.auth.PhoneService;
import com.kulvriksha.common.ApiException;
import com.kulvriksha.link.LinkRequest;
import com.kulvriksha.link.LinkRequestRepository;
import com.kulvriksha.link.LinkStatus;
import com.kulvriksha.person.PersonDtos.*;
import com.kulvriksha.photo.PhotoService;
import com.kulvriksha.user.Role;
import com.kulvriksha.user.User;
import com.kulvriksha.user.UserPrincipal;
import com.kulvriksha.user.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class PersonService {
    private final PersonRepository persons;
    private final RelationshipRepository rels;
    private final UserRepository users;
    private final PermissionService perms;
    private final FamilyLinker linker;
    private final PhoneService phones;
    private final LinkRequestRepository linkRequests;
    private final AuditService audit;
    private final PhotoService photos;

    public Person load(Long id) {
        return persons.findById(id).orElseThrow(() -> ApiException.notFound("Person"));
    }

    // ---------- mapping ----------

    public PersonDto toDto(Person p, boolean canEdit, boolean canDelete, User member) {
        return new PersonDto(p.getId(), p.getFirstName(), p.getLastName(), p.getGender(), p.getLiving(),
                p.getBirthDate(), p.getDeathDate(), canEdit ? p.getPhone() : null, canEdit ? p.getEmail() : null,
                p.getProfession(), p.getEducation(), p.getHobbies(), p.getCity(), p.getBio(),
                p.getDetails(), p.isPlaceholder(), member != null, canEdit, canDelete,
                member != null && member.getPhone() != null, member != null && member.getEmail() != null, p.avatarUrl());
    }

    public PersonDto toDto(UserPrincipal u, Person p) {
        return toDto(p, perms.canEdit(u, p), perms.canDelete(u, p), users.findByPersonId(p.getId()).orElse(null));
    }

    // ---------- tree ----------

    @Transactional(readOnly = true)
    public TreeResponse tree(UserPrincipal u, Long rootId) {
        Long root = rootId != null ? rootId : u.personId();
        if (root == null) return new TreeResponse(null, null, List.of(), List.of());
        Set<Long> ids;
        Set<Long> userFamily = u.personId() == null ? Set.of() : perms.family(u.personId());
        if (u.isAdmin()) {
            ids = userFamily.contains(root) ? userFamily : perms.family(root);
        } else {
            if (!userFamily.contains(root)) throw ApiException.forbidden("This person is not part of your family tree");
            ids = userFamily;
        }
        List<Person> list = persons.findAllById(ids);
        Set<Long> editable = perms.editable(u, list, userFamily);
        Map<Long, User> members = users.findByPersonIdIn(ids).stream().collect(Collectors.toMap(User::getPersonId, m -> m));
        List<PersonDto> dtos = list.stream().map(p -> toDto(p, editable.contains(p.getId()),
                !p.getId().equals(u.personId()) && (u.isAdmin() || (u.role() != Role.VIEWER
                        && u.id().equals(p.getCreatedBy()) && !members.containsKey(p.getId()))),
                members.get(p.getId()))).toList();
        List<RelDto> relDtos = rels.findTouching(ids).stream()
                .filter(r -> ids.contains(r.getFromId()) && ids.contains(r.getToId()))
                .map(r -> new RelDto(r.getId(), r.getType(), r.getFromId(), r.getToId())).toList();
        return new TreeResponse(root, u.personId(), dtos, relDtos);
    }

    // ---------- read / search ----------

    @Transactional(readOnly = true)
    public PersonDto get(UserPrincipal u, Long id) {
        perms.requireView(u, id);
        return toDto(u, load(id));
    }

    @Transactional(readOnly = true)
    public List<PersonSummary> search(UserPrincipal u, String q) {
        String needle = q == null ? "" : q.trim().toLowerCase();
        if (needle.length() < 1) return List.of();
        List<Person> found;
        if (u.isAdmin()) {
            found = persons.searchAll(needle, PageRequest.of(0, 50));
        } else {
            found = persons.findAllById(perms.family(u.personId())).stream()
                    .filter(p -> p.fullName().toLowerCase().contains(needle)).limit(50).toList();
        }
        return found.stream().map(p -> new PersonSummary(p.getId(), p.fullName(), p.getGender(), p.getLiving())).toList();
    }

    // ---------- write ----------

    void apply(Person p, PersonInput in) {
        p.setFirstName(in.firstName().trim());
        p.setLastName(in.lastName() == null ? null : in.lastName().trim());
        p.setGender(in.gender());
        p.setLiving(in.living());
        p.setBirthDate(in.birthDate());
        p.setDeathDate(in.deathDate());
        p.setProfession(blankToNull(in.profession()));
        p.setEducation(blankToNull(in.education()));
        p.setHobbies(blankToNull(in.hobbies()));
        p.setCity(blankToNull(in.city()));
        p.setBio(blankToNull(in.bio()));
        p.setDetails(in.details() == null ? new LinkedHashMap<>() : new LinkedHashMap<>(in.details()));
        if (p.isPlaceholder() && !p.getFirstName().startsWith("Unknown")) p.setPlaceholder(false);
        if (Boolean.TRUE.equals(p.getLiving())) p.setDeathDate(null);
    }

    public static String normalizeEmail(String s) {
        return s == null || s.isBlank() ? null : s.trim().toLowerCase(Locale.ROOT);
    }

    /** The person already recorded with this email or phone, if any. */
    private Optional<Person> findByContact(String email, String phone) {
        // Someone who signs in with it comes first: an older card may still carry the same email or phone.
        Optional<Person> byEmail = email == null ? Optional.empty()
                : users.findByEmail(email).map(User::getPersonId).flatMap(persons::findById).or(() -> persons.findByEmail(email));
        Optional<Person> byPhone = phone == null ? Optional.empty()
                : users.findByPhone(phone).map(User::getPersonId).flatMap(persons::findById).or(() -> persons.findByPhone(phone));
        if (byEmail.isPresent() && byPhone.isPresent() && !byEmail.get().getId().equals(byPhone.get().getId()))
            throw ApiException.conflict("CONTACT_MISMATCH", "That email and phone number belong to two different people");
        return byEmail.or(() -> byPhone);
    }

    private void requireFree(Person p, String email, String phone) {
        Person owner = findByContact(email, phone).filter(o -> !o.getId().equals(p.getId())).orElse(null);
        if (owner == null) return;
        String what = email != null ? "email" : "phone number";
        if (perms.family(p.getId()).contains(owner.getId()))
            throw ApiException.conflict("CONTACT_TAKEN", "That " + what + " already belongs to " + owner.fullName() + " in this tree");
        if (perms.isClaimed(p.getId()))
            throw ApiException.conflict("CONTACT_TAKEN", "That " + what + " already belongs to another member");
        throw ApiException.conflict("CONTACT_ELSEWHERE", "That " + what + " belongs to someone in another family tree.");
    }

    /** Asks the other family to join a card in this tree with the person who has this email or phone. */
    @Transactional
    public AddRelativeResponse requestSamePerson(UserPrincipal u, Long id, SameAsRequest req) {
        if (u.role() == Role.VIEWER) throw ApiException.forbidden("Viewers cannot connect family trees");
        Person card = load(id);
        perms.requireEdit(u, card);
        Person target = findByContact(normalizeEmail(req.email()), phones.normalizeOptional(req.phone()))
                .orElseThrow(() -> ApiException.notFound("Person"));
        if (perms.isClaimed(id) || perms.family(id).contains(target.getId()))
            throw ApiException.badRequest("Only a card for someone who hasn't joined can be connected to another tree");
        return requestLink(u, id, target, Relation.SAME, null, card.fullName());
    }

    private AddRelativeResponse requestLink(UserPrincipal u, Long anchorId, Person target, Relation relation, Long otherParentId, String name) {
        if (linkRequests.existsByAnchorPersonIdAndTargetPersonIdAndStatus(anchorId, target.getId(), LinkStatus.PENDING))
            return new AddRelativeResponse("LINK_REQUESTED", null, null,
                    "You have already asked to connect with this person. They will appear in your tree once their family approves.");
        LinkRequest lr = new LinkRequest();
        lr.setRequesterId(u.id());
        lr.setAnchorPersonId(anchorId);
        lr.setTargetPersonId(target.getId());
        lr.setRelation(relation);
        lr.setOtherParentId(otherParentId);
        lr.setMessage(name);
        lr = linkRequests.save(lr);
        audit.log(u.id(), "LINK_REQUEST", "PERSON", target.getId(), "anchor " + anchorId);
        return new AddRelativeResponse("LINK_REQUESTED", null, lr.getId(),
                "This person is already in another family tree, so we've asked their family to connect with yours. "
                        + "They will appear in your tree once the request is approved.");
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    @Transactional
    public PersonDto update(UserPrincipal u, Long id, PersonInput in) {
        Person p = load(id);
        perms.requireEdit(u, p);
        String newPhone = phones.normalizeOptional(in.phone());
        if (!Objects.equals(newPhone, p.getPhone())) {
            if (users.findByPersonId(id).filter(m -> m.getPhone() != null).isPresent())
                throw ApiException.badRequest("This member logs in with their phone number, so it can't be changed here");
            requireFree(p, null, newPhone);
            p.setPhone(newPhone);
        }
        String newEmail = normalizeEmail(in.email());
        if (!Objects.equals(newEmail, p.getEmail())) {
            if (users.findByPersonId(id).filter(m -> m.getEmail() != null).isPresent())
                throw ApiException.badRequest("This member signs in with their Google email, so it can't be changed here");
            requireFree(p, newEmail, null);
            p.setEmail(newEmail);
        }
        apply(p, in);
        persons.save(p);
        audit.log(u.id(), "PERSON_UPDATE", "PERSON", id, p.fullName());
        return toDto(u, p);
    }

    @Transactional
    public AddRelativeResponse addRelative(UserPrincipal u, Long anchorId, AddRelativeRequest req) {
        if (u.role() == Role.VIEWER) throw ApiException.forbidden("Viewers cannot add family members");
        if (req.relation() == Relation.SAME) throw ApiException.badRequest("That is not a family relation");
        Person anchor = load(anchorId);
        perms.requireEdit(u, anchor);

        if (req.existingPersonId() != null) {
            Person target = load(req.existingPersonId());
            perms.requireView(u, target.getId());
            connect(u, anchorId, target.getId(), req);
            audit.log(u.id(), "RELATION_ADD", "PERSON", target.getId(), req.relation() + " of " + anchor.fullName());
            return new AddRelativeResponse("LINKED", target.getId(), null, target.fullName() + " linked");
        }

        PersonInput in = req.person();
        if (in == null) throw ApiException.badRequest("Person details are required");
        String phone = phones.normalizeOptional(in.phone());
        String email = normalizeEmail(in.email());
        Optional<Person> existing = findByContact(email, phone);
        if (existing.isPresent()) {
            Person target = existing.get();
            if (perms.canView(u, target.getId())) {
                connect(u, anchorId, target.getId(), req);
                audit.log(u.id(), "RELATION_ADD", "PERSON", target.getId(), req.relation() + " of " + anchor.fullName());
                return new AddRelativeResponse("LINKED", target.getId(), null,
                        target.fullName() + " is already in your family. Linked them instead of creating a duplicate.");
            }
            return requestLink(u, anchorId, target, req.relation(), req.otherParentId(),
                    in.firstName() + " " + Objects.toString(in.lastName(), ""));
        }
        Person p = new Person();
        apply(p, in);
        p.setPhone(phone);
        p.setEmail(email);
        p.setCreatedBy(u.id());
        p = persons.save(p);
        connect(u, anchorId, p.getId(), req);
        audit.log(u.id(), "PERSON_CREATE", "PERSON", p.getId(), req.relation() + " of " + anchor.fullName());
        return new AddRelativeResponse("CREATED", p.getId(), null, p.fullName() + " added");
    }

    private void connect(UserPrincipal u, Long anchorId, Long targetId, AddRelativeRequest req) {
        linker.connect(anchorId, targetId, req.relation(), req.otherParentId(), u.id());
        if (req.alsoParentOf() == null || req.alsoParentOf().isEmpty()) return;
        // The new person can only become the partner's co-parent: the anchor, or the anchor's other parent.
        Set<Long> partners = switch (req.relation()) {
            case SPOUSE -> Set.of(anchorId);
            case PARENT -> new HashSet<>(linker.parentsOf(anchorId));
            default -> Set.of();
        };
        for (Long childId : req.alsoParentOf()) {
            perms.requireEdit(u, load(childId));
            List<Long> parents = linker.parentsOf(childId);
            if (parents.contains(targetId)) continue;
            if (parents.size() != 1 || !partners.contains(parents.getFirst()))
                throw ApiException.badRequest("Only children with one recorded parent in this couple can be added");
            linker.addParent(targetId, childId, u.id());
            audit.log(u.id(), "RELATION_ADD", "PERSON", targetId, "PARENT of person " + childId);
        }
    }

    @Transactional
    public void delete(UserPrincipal u, Long id) {
        Person p = load(id);
        if (!perms.canDelete(u, p)) throw ApiException.forbidden("You are not allowed to delete " + p.fullName());
        users.findByPersonId(id).ifPresent(owner -> {
            owner.setPersonId(null);
            users.save(owner);
        });
        photos.deleteAllForPerson(id);
        persons.delete(p);
        audit.log(u.id(), "PERSON_DELETE", "PERSON", id, p.fullName());
    }

    @Transactional
    public void deleteRelationship(UserPrincipal u, Long relId) {
        Relationship r = rels.findById(relId).orElseThrow(() -> ApiException.notFound("Relationship"));
        if (!u.isAdmin()) {
            perms.requireEdit(u, load(r.getFromId()));
            perms.requireEdit(u, load(r.getToId()));
        }
        rels.delete(r);
        audit.log(u.id(), "RELATION_DELETE", "RELATIONSHIP", relId, r.getType() + " " + r.getFromId() + "->" + r.getToId());
    }
}
