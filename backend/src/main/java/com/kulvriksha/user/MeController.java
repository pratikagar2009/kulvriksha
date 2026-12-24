package com.kulvriksha.user;

import com.kulvriksha.audit.AuditService;
import com.kulvriksha.auth.PhoneService;
import com.kulvriksha.common.ApiException;
import com.kulvriksha.person.Gender;
import com.kulvriksha.person.Person;
import com.kulvriksha.person.PersonDtos.PersonDto;
import com.kulvriksha.person.PersonRepository;
import com.kulvriksha.person.PersonService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.text.Normalizer;
import java.util.Optional;

@RestController
@RequestMapping("/api/me")
@RequiredArgsConstructor
public class MeController {
    private final UserRepository users;
    private final PersonRepository persons;
    private final PersonService personService;
    private final AuditService audit;

    public record MeResponse(Long userId, String login, Role role, PersonDto person, boolean pendingProfile) {}

    public record OnboardRequest(@NotBlank @Size(max = 80) String firstName, @Size(max = 80) String lastName,
                                 @NotNull Gender gender, boolean startFresh) {}

    @GetMapping
    @Transactional(readOnly = true)
    public MeResponse me() {
        User u = users.findById(CurrentUser.get().id()).orElseThrow(() -> ApiException.notFound("User"));
        return build(u);
    }

    public MeResponse build(User u) {
        PersonDto person = u.getPersonId() == null ? null
                : persons.findById(u.getPersonId()).map(p -> personService.toDto(UserPrincipal.of(u), p)).orElse(null);
        boolean pending = u.getPersonId() == null && claimable(u).isPresent();
        return new MeResponse(u.getId(), u.getEmail() != null ? u.getEmail() : PhoneService.mask(u.getPhone()), u.getRole(), person, pending);
    }

    private Optional<Person> claimable(User u) {
        // Only ever match on something the member has proved is theirs.
        return (u.getEmail() != null ? persons.findByEmail(u.getEmail()) : persons.findByPhone(u.getPhone())).filter(p -> users.findByPersonId(p.getId()).isEmpty());
    }

    static String norm(String s) {
        if (s == null) return "";
        return Normalizer.normalize(s, Normalizer.Form.NFKD).toLowerCase().replaceAll("[^\\p{L}]", "");
    }

    static boolean namesMatch(String givenFirst, String givenLast, Person p) {
        String gf = norm(givenFirst), pf = norm(p.getFirstName());
        if (gf.isEmpty() || pf.isEmpty()) return false;
        if (gf.equals(pf)) return true;
        String gFull = gf + norm(givenLast), pFull = pf + norm(p.getLastName());
        return gFull.equals(pFull) || pf.startsWith(gf) || gf.startsWith(pf);
    }

    /**
     * First login: claim the profile a relative already created with this email or phone (when the name matches),
     * or start a fresh tree.
     */
    @PostMapping("/onboard")
    @Transactional
    public MeResponse onboard(@Valid @RequestBody OnboardRequest req) {
        User u = users.findById(CurrentUser.get().id()).orElseThrow(() -> ApiException.notFound("User"));
        if (u.getPersonId() != null) throw ApiException.conflict("ALREADY_ONBOARDED", "Your profile is already set up");
        Optional<Person> candidate = claimable(u);
        if (candidate.isPresent() && !req.startFresh()) {
            Person p = candidate.get();
            if (!namesMatch(req.firstName(), req.lastName(), p))
                throw new ApiException(HttpStatus.CONFLICT, "NAME_MISMATCH",
                        "You were added to a family tree under a different name. "
                                + "Enter the name your family used, or start a fresh tree.");
            u.setPersonId(p.getId());
            if (p.getLiving() == null) p.setLiving(true);
            persons.save(p);
            users.save(u);
            audit.log(u.getId(), "PROFILE_CLAIM", "PERSON", p.getId(), p.fullName());
            return build(u);
        }
        Person p = new Person();
        p.setFirstName(req.firstName().trim());
        p.setLastName(req.lastName() == null ? null : req.lastName().trim());
        p.setGender(req.gender());
        p.setLiving(true);
        if (u.getEmail() != null && persons.findByEmail(u.getEmail()).isEmpty()) p.setEmail(u.getEmail());
        if (u.getPhone() != null && persons.findByPhone(u.getPhone()).isEmpty()) p.setPhone(u.getPhone());
        p.setCreatedBy(u.getId());
        p = persons.save(p);
        u.setPersonId(p.getId());
        users.save(u);
        audit.log(u.getId(), "PROFILE_CREATE", "PERSON", p.getId(), p.fullName());
        return build(u);
    }
}
