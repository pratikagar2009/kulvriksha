package com.kulvriksha.person;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface PersonRepository extends JpaRepository<Person, Long> {
    Optional<Person> findByPhone(String phone);

    Optional<Person> findByEmail(String email);

    @Query("""
            select p from Person p
            where lower(concat(p.firstName, ' ', coalesce(p.lastName, ''))) like lower(concat('%', :q, '%'))
            order by p.firstName""")
    List<Person> searchAll(String q, Pageable page);
}
