package com.kulvriksha.photo;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface PhotoRepository extends JpaRepository<Photo, Long> {
    List<Photo> findByPersonIdOrderByCreatedAtDesc(Long personId);

    long countByPersonIdAndUploaderId(Long personId, Long uploaderId);

    @Modifying
    @Query("update Photo p set p.personId = :keep where p.personId = :merge")
    int movePhotos(Long merge, Long keep);
}
