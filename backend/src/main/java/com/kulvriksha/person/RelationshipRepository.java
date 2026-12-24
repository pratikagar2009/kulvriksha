package com.kulvriksha.person;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.Collection;
import java.util.List;

public interface RelationshipRepository extends JpaRepository<Relationship, Long> {

    @Query("select r from Relationship r where r.fromId in :ids or r.toId in :ids")
    List<Relationship> findTouching(Collection<Long> ids);

    List<Relationship> findByTypeAndToId(RelType type, Long toId);

    List<Relationship> findByTypeAndFromId(RelType type, Long fromId);

    boolean existsByTypeAndFromIdAndToId(RelType type, Long fromId, Long toId);
}
