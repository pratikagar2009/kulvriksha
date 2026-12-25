package com.kulvriksha.person;

import com.kulvriksha.person.PersonDtos.*;
import com.kulvriksha.user.CurrentUser;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class PersonController {
    private final PersonService service;

    @GetMapping("/tree")
    public TreeResponse tree(@RequestParam(required = false) Long root) {
        return service.tree(CurrentUser.get(), root);
    }

    @GetMapping("/persons/search")
    public List<PersonSummary> search(@RequestParam String q) {
        return service.search(CurrentUser.get(), q);
    }

    @GetMapping("/persons/{id}")
    public PersonDto get(@PathVariable Long id) {
        return service.get(CurrentUser.get(), id);
    }

    @PutMapping("/persons/{id}")
    public PersonDto update(@PathVariable Long id, @Valid @RequestBody PersonInput in) {
        return service.update(CurrentUser.get(), id, in);
    }

    @DeleteMapping("/persons/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        service.delete(CurrentUser.get(), id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/persons/{id}/relatives")
    public AddRelativeResponse addRelative(@PathVariable Long id, @Valid @RequestBody AddRelativeRequest req) {
        return service.addRelative(CurrentUser.get(), id, req);
    }

    @PostMapping("/persons/{id}/same-as")
    public AddRelativeResponse sameAs(@PathVariable Long id, @Valid @RequestBody SameAsRequest req) {
        return service.requestSamePerson(CurrentUser.get(), id, req);
    }

    @DeleteMapping("/relationships/{id}")
    public ResponseEntity<Void> deleteRelationship(@PathVariable Long id) {
        service.deleteRelationship(CurrentUser.get(), id);
        return ResponseEntity.noContent().build();
    }
}
