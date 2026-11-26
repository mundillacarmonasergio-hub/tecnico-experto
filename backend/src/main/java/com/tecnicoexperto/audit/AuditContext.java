package com.tecnicoexperto.audit;

import java.util.UUID;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/** Set only from a successfully verified identity, never from request JSON. */
public final class AuditContext {
    static final String ACTOR = AuditContext.class.getName() + ".actor";

    private AuditContext() {}

    public static void identify(UUID userId) {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes) {
            attributes.getRequest().setAttribute(ACTOR, userId);
        }
    }
}
