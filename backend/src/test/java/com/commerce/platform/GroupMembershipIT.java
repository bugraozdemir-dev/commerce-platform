package com.commerce.platform;

import com.commerce.platform.admin.AdminPrincipal;
import com.commerce.platform.admin.domain.AdminRole;
import com.commerce.platform.admin.domain.AdminUser;
import com.commerce.platform.admin.domain.AdminUserRepository;
import com.commerce.platform.identity.CustomerGroups;
import com.commerce.platform.identity.application.MembershipReviewService;
import com.commerce.platform.notifications.infrastructure.OutboxWorker;
import com.commerce.platform.shared.ApiException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Import({PostgresTestcontainersConfig.class, CapturingMailConfig.class, InMemoryStorageConfig.class})
class GroupMembershipIT {

    private static final String MEMBERSHIPS = "/api/v1/me/group-memberships";
    private static final String REVIEW = "/api/v1/admin/group-memberships";
    private static final byte[] PDF = "%PDF-1.4\n%belge\n".getBytes(StandardCharsets.UTF_8);
    private static final byte[] PNG = {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00};
    private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0x00};

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;
    @Autowired AdminUserRepository adminUsers;
    @Autowired PasswordEncoder encoder;
    @Autowired OutboxWorker worker;
    @Autowired CustomerGroups groups;
    @Autowired MembershipReviewService review;
    @Autowired InMemoryStorageConfig.InMemoryObjectStorage storage;
    @Autowired CapturingMailConfig.CapturingMailSender mail;

    record Account(UUID id, String email, Cookie session) {}

    AdminPrincipal owner;

    @BeforeEach
    void setUp() {
        owner = admin(AdminRole.OWNER);
    }

    // ---------- yardımcılar
    private AdminPrincipal admin(AdminRole role) {
        return AdminPrincipal.from(adminUsers.save(new AdminUser("g-" + UUID.randomUUID() + "@example.com",
            encoder.encode("not-used-password-1"), role)));
    }

    private Account registerCustomer() throws Exception {
        String email = "m-" + UUID.randomUUID() + "@example.com";
        String body = """
            {"email":"%s","password":"uzun-bir-parola-123","firstName":"Ayşe","lastName":"Yılmaz",
             "termsAccepted":true,"termsVersion":"draft-1","marketingConsent":false}
            """.formatted(email);
        MvcResult r = mvc.perform(post("/api/v1/auth/register").with(csrf())
            .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isCreated()).andReturn();
        JsonNode node = json.readTree(r.getResponse().getContentAsString());
        return new Account(UUID.fromString(node.get("id").asText()), email, r.getResponse().getCookie("CUSTOMER_SESSION"));
    }

    private ResultActions apply(Account who, byte[] file, String claimedType, String groupCode) throws Exception {
        return mvc.perform(multipart(MEMBERSHIPS).file(new MockMultipartFile("document", "belge", claimedType, file))
            .param("groupCode", groupCode).with(csrf()).cookie(who.session()));
    }

    private UUID applyOk(Account who) throws Exception {
        String res = apply(who, PDF, "application/pdf", "STUDENT").andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsString();
        return UUID.fromString(json.readTree(res).get("id").asText());
    }

    private ResultActions decide(AdminPrincipal by, UUID id, String action, String body) throws Exception {
        var req = post(REVIEW + "/" + id + "/" + action).with(user(by)).with(csrf());
        return mvc.perform(body == null ? req : req.contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private void drain() {
        int guard = 0;
        while (worker.processBatch() > 0 && guard++ < 20) {
            // kuyruk boşalana kadar
        }
    }

    private String documentKey(UUID membershipId) {
        return jdbc.queryForObject("select document_key from customer_group_memberships where id = ?", String.class, membershipId);
    }

    private String groupMemberShipStatus(UUID membershipId) {
        return jdbc.queryForObject("select status from customer_group_memberships where id = ?", String.class, membershipId);
    }

    // ---------- başvuru
    @Test
    void applyCreatesPendingMembershipAndStoresDocument() throws Exception {
        Account a = registerCustomer();
        UUID id = applyOk(a);
        assertThat(groupMemberShipStatus(id)).isEqualTo("PENDING");
        String key = documentKey(id);
        assertThat(key).startsWith("membership-documents/");
        assertThat(storage.objects).containsKey(key);

        mvc.perform(get("/api/v1/groups").cookie(a.session())).andExpect(status().isOk())
            .andExpect(jsonPath("$[?(@.code=='STUDENT')]").exists());
        mvc.perform(get(MEMBERSHIPS).cookie(a.session())).andExpect(status().isOk())
            .andExpect(jsonPath("$[0].status").value("PENDING")).andExpect(jsonPath("$[0].groupCode").value("STUDENT"));
    }

    @Test
    void documentTypeComesFromContentNotFromClaimedType() throws Exception {
        Account a = registerCustomer();
        apply(a, "merhaba dunya".getBytes(StandardCharsets.UTF_8), "application/pdf", "STUDENT")
            .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_DOCUMENT_TYPE"));
        apply(a, new byte[] {'M', 'Z', 0, 0}, "image/png", "STUDENT")
            .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_DOCUMENT_TYPE"));
        apply(a, new byte[0], "application/pdf", "STUDENT")
            .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("EMPTY_DOCUMENT"));

        byte[] big = new byte[5 * 1024 * 1024 + 1];
        System.arraycopy(PDF, 0, big, 0, PDF.length);
        apply(a, big, "application/pdf", "STUDENT")
            .andExpect(status().isPayloadTooLarge()).andExpect(jsonPath("$.code").value("DOCUMENT_TOO_LARGE"));
    }

    @Test
    void jpegAndPngAreAccepted() throws Exception {
        apply(registerCustomer(), PNG, "image/png", "STUDENT").andExpect(status().isCreated());
        apply(registerCustomer(), JPEG, "image/jpeg", "STUDENT").andExpect(status().isCreated());
    }

    @Test
    void secondApplicationWhilePendingIsRejectedBeforeUploading() throws Exception {
        Account a = registerCustomer();
        applyOk(a);
        int objectsBefore = storage.objects.size();
        apply(a, PDF, "application/pdf", "STUDENT").andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("APPLICATION_PENDING"));
        assertThat(storage.objects).hasSize(objectsBefore);
        apply(a, PDF, "application/pdf", "YOK_BOYLE_GRUP").andExpect(status().isNotFound());
    }

    @Test
    void databaseAllowsOnlyOneOpenMembershipPerCustomerAndGroup() throws Exception {
        Account a = registerCustomer();
        applyOk(a);
        UUID groupId = jdbc.queryForObject("select id from customer_groups where code = 'STUDENT'", UUID.class);
        assertThatThrownBy(() -> jdbc.update("insert into customer_group_memberships (id, customer_id, group_id, status) "
            + "values (?, ?, ?, 'PENDING')", UUID.randomUUID(), a.id(), groupId))
            .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void customersSeeOnlyTheirOwnMemberships() throws Exception {
        applyOk(registerCustomer());
        mvc.perform(get(MEMBERSHIPS).cookie(registerCustomer().session())).andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(0));
    }

    // ---------- onay
    @Test
    void approveSetsValidityNotifiesAndDeletesDocument() throws Exception {
        Account a = registerCustomer();
        UUID id = applyOk(a);
        String key = documentKey(id);

        decide(owner, id, "approve", null).andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("APPROVED")).andExpect(jsonPath("$.validUntil").exists());
        assertThat(jdbc.queryForObject("select valid_until between now() + interval '364 days' and now() + interval '366 days' "
            + "from customer_group_memberships where id = ?", Boolean.class, id)).isTrue();
        assertThat(groups.activeGroupCodes(a.id())).contains("STUDENT");

        drain();
        assertThat(storage.objects).doesNotContainKey(key);
        assertThat(documentKey(id)).isNull();
        assertThat(mail.sent.stream().anyMatch(m -> a.email().equals(m.getTo()[0]) && m.getSubject().contains("onaylandı"))).isTrue();
        mvc.perform(get(MEMBERSHIPS).cookie(a.session())).andExpect(jsonPath("$[0].status").value("APPROVED"));
    }

    @Test
    void decidingTwiceIsRejected() throws Exception {
        UUID id = applyOk(registerCustomer());
        decide(owner, id, "approve", null).andExpect(status().isOk());
        decide(owner, id, "approve", null).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("NOT_PENDING"));
        decide(owner, id, "reject", "{\"reason\":\"geç kaldınız\"}").andExpect(status().isConflict());
        decide(owner, UUID.randomUUID(), "approve", null).andExpect(status().isNotFound());
    }

    @Test
    void concurrentApprovalsSucceedExactlyOnce() throws Exception {
        UUID id = applyOk(registerCustomer());
        AdminPrincipal other = admin(AdminRole.SUPPORT);

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Boolean>> futures = new ArrayList<>();
        for (AdminPrincipal who : List.of(owner, other)) {
            futures.add(pool.submit(() -> {
                start.await();
                try {
                    review.approve(who, id);
                    return true;
                } catch (ApiException e) {
                    return false;
                }
            }));
        }
        start.countDown();
        int succeeded = 0;
        for (Future<Boolean> f : futures) {
            if (f.get()) {
                succeeded++;
            }
        }
        pool.shutdown();
        assertThat(succeeded).isEqualTo(1);
    }

    // ---------- red, geri çekme, iptal, süre dolumu
    @Test
    void rejectNeedsReasonDeletesDocumentAndAllowsReapply() throws Exception {
        Account a = registerCustomer();
        UUID id = applyOk(a);
        String key = documentKey(id);

        decide(owner, id, "reject", "{\"reason\":\"  \"}").andExpect(status().isBadRequest());
        decide(owner, id, "reject", "{\"reason\":\"Belge okunmuyor\"}").andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("REJECTED"));
        drain();
        assertThat(storage.objects).doesNotContainKey(key);
        assertThat(mail.sent.stream().anyMatch(m -> a.email().equals(m.getTo()[0]) && m.getText().contains("Belge okunmuyor"))).isTrue();
        mvc.perform(get(MEMBERSHIPS).cookie(a.session())).andExpect(jsonPath("$[0].rejectionReason").value("Belge okunmuyor"));

        apply(a, PDF, "application/pdf", "STUDENT").andExpect(status().isCreated());
    }

    @Test
    void withdrawDeletesDocumentAndOnlyTheOwnerCanWithdraw() throws Exception {
        Account a = registerCustomer();
        UUID id = applyOk(a);
        String key = documentKey(id);

        mvc.perform(delete(MEMBERSHIPS + "/" + id).with(csrf()).cookie(registerCustomer().session())).andExpect(status().isNotFound());
        assertThat(groupMemberShipStatus(id)).isEqualTo("PENDING");

        mvc.perform(delete(MEMBERSHIPS + "/" + id).with(csrf()).cookie(a.session())).andExpect(status().isNoContent());
        drain();
        assertThat(groupMemberShipStatus(id)).isEqualTo("WITHDRAWN");
        assertThat(storage.objects).doesNotContainKey(key);
    }

    @Test
    void revokeEndsAnApprovedMembership() throws Exception {
        Account a = registerCustomer();
        UUID id = applyOk(a);
        decide(owner, id, "revoke", "{\"reason\":\"x\"}").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("NOT_APPROVED"));
        decide(owner, id, "approve", null).andExpect(status().isOk());
        decide(owner, id, "revoke", "{\"reason\":\"Öğrencilik sona erdi\"}").andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("REVOKED"));
        assertThat(groups.activeGroupCodes(a.id())).isEmpty();
    }

    @Test
    void expiredMembershipGivesNoGroupAndAllowsReapply() throws Exception {
        Account a = registerCustomer();
        UUID id = applyOk(a);
        decide(owner, id, "approve", null).andExpect(status().isOk());
        apply(a, PDF, "application/pdf", "STUDENT").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ALREADY_MEMBER"));

        jdbc.update("update customer_group_memberships set valid_until = now() - interval '1 day' where id = ?", id);
        assertThat(groups.activeGroupCodes(a.id())).isEmpty();
        mvc.perform(get(MEMBERSHIPS).cookie(a.session())).andExpect(jsonPath("$[0].status").value("EXPIRED"));

        apply(a, PDF, "application/pdf", "STUDENT").andExpect(status().isCreated());
        assertThat(groupMemberShipStatus(id)).isEqualTo("EXPIRED");
    }

    // ---------- admin: belge, yetki, gruplar
    @Test
    void adminCanViewPendingDocumentOnlyAndViewsAreAudited() throws Exception {
        UUID id = applyOk(registerCustomer());
        mvc.perform(get(REVIEW + "/" + id + "/document").with(user(owner))).andExpect(status().isOk())
            .andExpect(content().bytes(PDF))
            .andExpect(header().string("Content-Type", "application/pdf"))
            .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.containsString("attachment")));
        assertThat(jdbc.queryForObject("select count(*) from admin_audit_log where action = 'MEMBERSHIP_DOCUMENT_VIEWED' and resource_id = ?",
            Integer.class, id.toString())).isEqualTo(1);

        decide(owner, id, "approve", null).andExpect(status().isOk());
        mvc.perform(get(REVIEW + "/" + id + "/document").with(user(owner))).andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("DOCUMENT_UNAVAILABLE"));
    }

    @Test
    void reviewListShowsPendingApplicationsAndRolesAreEnforced() throws Exception {
        UUID id = applyOk(registerCustomer());
        mvc.perform(get(REVIEW).with(user(admin(AdminRole.SUPPORT)))).andExpect(status().isOk())
            .andExpect(jsonPath("$.items[?(@.id=='" + id + "')].hasDocument").value(true));
        mvc.perform(get(REVIEW).with(user(admin(AdminRole.CATALOG_MANAGER)))).andExpect(status().isForbidden());
        decide(admin(AdminRole.CATALOG_MANAGER), id, "approve", null).andExpect(status().isForbidden());
        mvc.perform(get(REVIEW)).andExpect(status().isUnauthorized());
        mvc.perform(get(REVIEW).param("status", "BOZUK").with(user(owner))).andExpect(status().isBadRequest());
    }

    @Test
    void groupAdminIsOwnerOnlyAndInactiveGroupsCannotBeAppliedTo() throws Exception {
        String code = "T" + UUID.randomUUID().toString().substring(0, 8).toUpperCase().replace("-", "");
        String body = "{\"code\":\"" + code + "\",\"name\":\"Test Grubu\",\"validityDays\":30,\"active\":true}";

        mvc.perform(post("/api/v1/admin/customer-groups").with(user(admin(AdminRole.SUPPORT))).with(csrf())
            .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isForbidden());
        MvcResult created = mvc.perform(post("/api/v1/admin/customer-groups").with(user(owner)).with(csrf())
            .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isCreated()).andReturn();
        mvc.perform(post("/api/v1/admin/customer-groups").with(user(owner)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("GROUP_CODE_TAKEN"));
        mvc.perform(post("/api/v1/admin/customer-groups").with(user(owner)).with(csrf())
            .contentType(MediaType.APPLICATION_JSON).content(body.replace(code, "kucuk harf"))).andExpect(status().isBadRequest());

        Account a = registerCustomer();
        apply(a, PDF, "application/pdf", code).andExpect(status().isCreated()); // aktifken başvurulabilir

        String id = json.readTree(created.getResponse().getContentAsString()).get("id").asText();
        mvc.perform(put("/api/v1/admin/customer-groups/" + id).with(user(owner)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(body.replace("\"active\":true", "\"active\":false")))
            .andExpect(status().isOk());
        apply(registerCustomer(), PDF, "application/pdf", code).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/groups").cookie(a.session())).andExpect(jsonPath("$[?(@.code=='" + code + "')]").isEmpty());
    }

    @Test
    void anonymousCannotApply() throws Exception {
        mvc.perform(get(MEMBERSHIPS)).andExpect(status().isUnauthorized());
        mvc.perform(multipart(MEMBERSHIPS).file(new MockMultipartFile("document", "b", "application/pdf", PDF))
            .param("groupCode", "STUDENT").with(csrf())).andExpect(status().isUnauthorized());
    }
}
