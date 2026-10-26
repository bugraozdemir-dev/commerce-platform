package com.commerce.platform.admin;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/** Admin işlemlerinin denetim kaydı. Diğer modüllerin admin uçları da kullanır. Parola/sır yazılmaz. */
@Service
public class AdminAuditService {

    private static final String SQL = """
        insert into admin_audit_log (id, admin_user_id, action, resource_type, resource_id, details, ip_address)
        values (?, ?, ?, ?, ?, ?::jsonb, ?)
        """;

    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;

    AdminAuditService(JdbcTemplate jdbc, ObjectMapper mapper) {
        this.jdbc = jdbc;
        this.mapper = mapper;
    }

    /** İstek bağlamındaki IP otomatik alınır (istek dışı çağrılarda null). */
    public void record(AdminPrincipal principal, String action, String resourceType, String resourceId,
                       Map<String, Object> details) {
        record(principal.getId(), action, resourceType, resourceId, details, currentIp());
    }

    public void record(UUID adminUserId, String action, String resourceType, String resourceId,
                       Map<String, Object> details, String ipAddress) {
        String json;
        try {
            json = mapper.writeValueAsString(details == null ? Map.of() : details);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Audit details serileştirilemedi", e);
        }
        jdbc.update(SQL, UUID.randomUUID(), adminUserId, action, resourceType, resourceId, json, ipAddress);
    }

    private static String currentIp() {
        return RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes s
            ? s.getRequest().getRemoteAddr() : null;
    }
}
