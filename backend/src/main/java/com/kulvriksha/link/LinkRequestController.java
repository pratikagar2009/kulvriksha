package com.kulvriksha.link;

import com.kulvriksha.link.LinkRequestService.LinkRequestDto;
import com.kulvriksha.user.CurrentUser;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/link-requests")
@RequiredArgsConstructor
public class LinkRequestController {
    private final LinkRequestService service;

    @GetMapping
    public List<LinkRequestDto> list() {
        return service.list(CurrentUser.get());
    }

    @GetMapping("/pending-count")
    public Map<String, Long> count() {
        return Map.of("count", service.pendingCount(CurrentUser.get()));
    }

    @PostMapping("/{id}/approve")
    public LinkRequestDto approve(@PathVariable Long id) {
        return service.resolve(CurrentUser.get(), id, true);
    }

    @PostMapping("/{id}/reject")
    public LinkRequestDto reject(@PathVariable Long id) {
        return service.resolve(CurrentUser.get(), id, false);
    }
}
