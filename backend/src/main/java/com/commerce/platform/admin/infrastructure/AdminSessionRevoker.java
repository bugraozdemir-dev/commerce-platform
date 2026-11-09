package com.commerce.platform.admin.infrastructure;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Bir yöneticinin ADMIN oturumlarını siler (rol/durum/şifre değişince yetki gecikmesi olmasın).
 * Müşteri oturumlarına dokunmaz: aynı e-postayla bir müşteri hesabı olabilir; oturum, güvenlik bağlamında ROLE_ADMIN_* yetkisi taşıyorsa admin oturumudur.
 * VARSAYIM (testle sınanır): spring_session.principal_name yöneticinin e-postasıdır ve yetki adları serileştirilmiş bağlamda düz metin olarak geçer.
 */
@Component
public class AdminSessionRevoker {

    private static final String ADMIN_SESSIONS = "from spring_session s where lower(s.principal_name) = lower(?) and s.primary_id in ("
        + "select a.session_primary_id from spring_session_attributes a where a.attribute_name = 'SPRING_SECURITY_CONTEXT' "
        + "and position(convert_to('ROLE_ADMIN_', 'UTF8') in a.attribute_bytes) > 0)";

    private final JdbcTemplate jdbc;

    AdminSessionRevoker(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public int revokeAll(String email) {
        return jdbc.update("delete " + ADMIN_SESSIONS, email);
    }

    /** keepSessionId: şu anki oturum açık kalır (kendi şifresini değiştiren kullanıcı). */
    public int revokeOthers(String email, String keepSessionId) {
        return jdbc.update("delete " + ADMIN_SESSIONS + " and s.session_id <> ?", email, keepSessionId);
    }
}
