package com.kulvriksha.audit;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class AuditService {
    private final AuditRepository repo;

    public void log(Long actorId, String action, String entityType, Long entityId, String details) {
        AuditLog a = new AuditLog();
        a.setActorId(actorId);
        a.setAction(action);
        a.setEntityType(entityType);
        a.setEntityId(entityId);
        a.setDetails(details == null ? null : details.length() > 1000 ? details.substring(0, 1000) : details);
        repo.save(a);
    }
}
