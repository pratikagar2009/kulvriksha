package com.kulvriksha.person;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PersonGrantRepository extends JpaRepository<PersonGrant, Long> {
    boolean existsByPersonIdAndUserId(Long personId, Long userId);

    List<PersonGrant> findByUserId(Long userId);

    List<PersonGrant> findByPersonId(Long personId);

    Optional<PersonGrant> findByPersonIdAndUserId(Long personId, Long userId);
}
