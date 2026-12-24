package com.kulvriksha.user;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {
    Optional<User> findByPhone(String phone);

    Optional<User> findByEmail(String email);

    Optional<User> findByGoogleSub(String googleSub);

    Optional<User> findByPersonId(Long personId);

    List<User> findByPersonIdIn(Collection<Long> personIds);

    long countByRoleAndActiveTrue(Role role);
}
