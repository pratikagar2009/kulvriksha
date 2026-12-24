package com.kulvriksha.admin;

import com.kulvriksha.admin.AdminService.*;
import com.kulvriksha.person.PersonService;
import com.kulvriksha.user.CurrentUser;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Secured by SecurityConfig: /api/admin/** requires ROLE_ADMIN. */
@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
public class AdminController {
    private final AdminService service;
    private final PersonService personService;

    @GetMapping("/users")
    public List<UserRow> users() { return service.users(); }

    @PutMapping("/users/{id}")
    public UserRow updateUser(@PathVariable Long id, @RequestBody UserUpdate in) {
        return service.updateUser(CurrentUser.get(), id, in);
    }

    @GetMapping("/grants")
    public List<GrantRow> grants() { return service.grants(); }

    @PostMapping("/grants")
    public ResponseEntity<Void> addGrant(@RequestBody GrantRequest in) {
        service.addGrant(CurrentUser.get(), in);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/grants/{personId}/{userId}")
    public ResponseEntity<Void> removeGrant(@PathVariable Long personId, @PathVariable Long userId) {
        service.removeGrant(CurrentUser.get(), personId, userId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/persons")
    public List<PersonRow> persons(@RequestParam(required = false) String q) { return service.persons(q); }

    @DeleteMapping("/persons/{id}")
    public ResponseEntity<Void> deletePerson(@PathVariable Long id) {
        personService.delete(CurrentUser.get(), id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/persons/merge")
    public ResponseEntity<Void> merge(@RequestBody MergeRequest in) {
        service.merge(CurrentUser.get(), in);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/audit")
    public List<AuditRow> audit() { return service.audit(); }
}
