package com.kulvriksha.person;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

public final class PersonDtos {
    private PersonDtos() {}

    public record PersonInput(
            @NotBlank @Size(max = 80) String firstName,
            @Size(max = 80) String lastName,
            @NotNull Gender gender,
            Boolean living,
            LocalDate birthDate,
            LocalDate deathDate,
            @Size(max = 20) String phone,
            @Email @Size(max = 254) String email,
            @Size(max = 120) String profession,
            @Size(max = 200) String education,
            @Size(max = 300) String hobbies,
            @Size(max = 120) String city,
            @Size(max = 4000) String bio,
            @Size(max = 30) Map<@Size(max = 60) String, @Size(max = 300) String> details) {}

    public record PersonDto(
            Long id, String firstName, String lastName, Gender gender, Boolean living,
            LocalDate birthDate, LocalDate deathDate, String phone, String email,
            String profession, String education, String hobbies, String city, String bio,
            Map<String, String> details, boolean placeholder, boolean claimed,
            boolean canEdit, boolean canDelete,
            /* true when it is what the member signs in with, so nobody can edit it */
            boolean phoneLocked, boolean emailLocked,
            String avatarUrl) {}

    public record RelDto(Long id, RelType type, Long fromId, Long toId) {}

    public record TreeResponse(Long rootId, Long meId, List<PersonDto> persons, List<RelDto> relationships) {}

    public record AddRelativeRequest(
            @NotNull Relation relation,
            @Valid PersonInput person,
            Long existingPersonId,
            Long otherParentId,
            /* children with one recorded parent who should get the new person as their second */
            @Size(max = 50) List<Long> alsoParentOf) {}

    /** "This card is the same person as whoever has this email or phone number." */
    public record SameAsRequest(@Size(max = 254) String email, @Size(max = 20) String phone) {}

    public record AddRelativeResponse(String status, Long personId, Long linkRequestId, String message) {}

    public record PersonSummary(Long id, String name, Gender gender, Boolean living) {}
}
