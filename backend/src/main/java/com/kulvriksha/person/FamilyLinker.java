package com.kulvriksha.person;

import com.kulvriksha.common.ApiException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.stream.Stream;

/** Creates relationship edges with genealogical sanity checks. */
@Component
@RequiredArgsConstructor
public class FamilyLinker {
    private final RelationshipRepository rels;
    private final PersonRepository persons;

    public List<Long> parentsOf(Long childId) {
        return rels.findByTypeAndToId(RelType.PARENT, childId).stream().map(Relationship::getFromId).toList();
    }

    public List<Long> spousesOf(Long id) {
        List<Long> out = new ArrayList<>();
        rels.findByTypeAndFromId(RelType.SPOUSE, id).forEach(r -> out.add(r.getToId()));
        rels.findByTypeAndToId(RelType.SPOUSE, id).forEach(r -> out.add(r.getFromId()));
        return out;
    }

    private Set<Long> ancestors(Long id) {
        Set<Long> seen = new HashSet<>();
        Deque<Long> q = new ArrayDeque<>(List.of(id));
        while (!q.isEmpty()) {
            for (Long p : parentsOf(q.poll())) if (seen.add(p)) q.add(p);
        }
        return seen;
    }

    public void connect(Long anchorId, Long targetId, Relation relation, Long otherParentId, Long actorId) {
        if (anchorId.equals(targetId)) throw ApiException.badRequest("A person cannot be related to themselves");
        switch (relation) {
            case PARENT -> {
                List<Long> existing = parentsOf(anchorId);
                if (existing.contains(targetId)) return;
                addParent(targetId, anchorId, actorId);
                if (existing.size() == 1) addSpouse(existing.getFirst(), targetId, actorId);
            }
            case CHILD -> {
                addParent(anchorId, targetId, actorId);
                if (otherParentId != null) {
                    if (!spousesOf(anchorId).contains(otherParentId))
                        throw ApiException.badRequest("The other parent must be a spouse of this person");
                    addParent(otherParentId, targetId, actorId);
                }
            }
            case SPOUSE -> addSpouse(anchorId, targetId, actorId);
            case SAME -> throw ApiException.badRequest("That is not a family relation");
            case SIBLING -> {
                List<Long> pa = parentsOf(anchorId);
                List<Long> pt = parentsOf(targetId);
                if (pa.isEmpty() && pt.isEmpty()) {
                    Person anchor = persons.findById(anchorId).orElseThrow(() -> ApiException.notFound("Person"));
                    Person ph = new Person();
                    ph.setFirstName("Unknown parent");
                    ph.setLastName(anchor.getLastName());
                    ph.setGender(Gender.OTHER);
                    ph.setPlaceholder(true);
                    ph.setCreatedBy(actorId);
                    ph = persons.save(ph);
                    addParent(ph.getId(), anchorId, actorId);
                    addParent(ph.getId(), targetId, actorId);
                } else if (Stream.concat(pa.stream(), pt.stream()).distinct().count() > 2) {
                    throw ApiException.conflict("PARENTS_DIFFER", "Both already have parents recorded in their own trees. "
                            + "If those are the same people, an admin can join the trees with Admin, People, Merge duplicates.");
                } else if (!pa.isEmpty()) {
                    for (Long p : pa) if (!pt.contains(p)) addParent(p, targetId, actorId);
                } else {
                    for (Long p : pt) addParent(p, anchorId, actorId);
                }
            }
        }
    }

    public void addParent(Long parentId, Long childId, Long actorId) {
        if (parentId.equals(childId)) throw ApiException.badRequest("A person cannot be their own parent");
        if (rels.existsByTypeAndFromIdAndToId(RelType.PARENT, parentId, childId)) return;
        if (parentsOf(childId).size() >= 2)
            throw ApiException.conflict("TOO_MANY_PARENTS", "This person already has two parents recorded");
        if (ancestors(parentId).contains(childId))
            throw ApiException.conflict("CYCLE", "That would make someone their own ancestor");
        if (spousesOf(parentId).contains(childId))
            throw ApiException.conflict("INVALID", "A spouse cannot also be a child");
        rels.save(new Relationship(RelType.PARENT, parentId, childId, actorId));
    }

    public void addSpouse(Long a, Long b, Long actorId) {
        if (a.equals(b)) throw ApiException.badRequest("A person cannot marry themselves");
        Long lo = Math.min(a, b), hi = Math.max(a, b);
        if (rels.existsByTypeAndFromIdAndToId(RelType.SPOUSE, lo, hi)) return;
        if (parentsOf(a).contains(b) || parentsOf(b).contains(a))
            throw ApiException.conflict("INVALID", "A parent and child cannot be spouses");
        rels.save(new Relationship(RelType.SPOUSE, lo, hi, actorId));
    }
}
