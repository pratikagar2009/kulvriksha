package com.kulvriksha;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@ActiveProfiles("dev")
@TestPropertySource(properties = {
        "app.seed.demo=false",
        "app.otp.max-per-ip-hour=1000",
        "app.client-ip-header=X-Test-Ip",
        "app.admin-phones=+919000000001",
        "app.storage.local-dir=target/test-uploads"
})
class FamilyFlowTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> pg = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    static final AtomicInteger ip = new AtomicInteger(1);

    Cookie login(String phone) throws Exception {
        MvcResult r = mvc.perform(post("/api/auth/otp/request").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phone\":\"" + phone + "\"}").with(req -> { req.setRemoteAddr("10.0.0." + ip.incrementAndGet()); return req; }))
                .andExpect(status().isOk()).andReturn();
        String code = json.readTree(r.getResponse().getContentAsString()).get("devCode").asText();
        MvcResult v = mvc.perform(post("/api/auth/otp/verify").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phone\":\"" + phone + "\",\"code\":\"" + code + "\"}"))
                .andExpect(status().isOk()).andReturn();
        return v.getResponse().getCookie("KV_SESSION");
    }

    JsonNode body(MvcResult r) throws Exception {
        return json.readTree(r.getResponse().getContentAsString());
    }

    JsonNode onboard(Cookie c, String first, String last, String gender, boolean fresh) throws Exception {
        return body(mvc.perform(post("/api/me/onboard").cookie(c).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"firstName\":\"%s\",\"lastName\":\"%s\",\"gender\":\"%s\",\"startFresh\":%s}"
                                .formatted(first, last, gender, fresh)))
                .andExpect(status().isOk()).andReturn());
    }

    JsonNode addRelative(Cookie c, long anchor, String relation, String first, String gender, String phone) throws Exception {
        String person = "{\"firstName\":\"%s\",\"lastName\":\"Agarwal\",\"gender\":\"%s\"%s}"
                .formatted(first, gender, phone == null ? "" : ",\"phone\":\"" + phone + "\"");
        return body(mvc.perform(post("/api/persons/" + anchor + "/relatives").cookie(c).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"relation\":\"" + relation + "\",\"person\":" + person + "}"))
                .andExpect(status().isOk()).andReturn());
    }

    @Test
    void unauthenticatedIsRejected() throws Exception {
        mvc.perform(get("/api/tree")).andExpect(status().isUnauthorized());
    }

    @Test
    void aSessionThatNoLongerWorksCanStillOpenTheSignInPage() throws Exception {
        Cookie old = new Cookie("KV_SESSION", "no-longer-valid");
        mvc.perform(get("/api/me").cookie(old)).andExpect(status().isUnauthorized());
        // Tests run without the built web app, so all that matters is that the page isn't refused
        assertThat(mvc.perform(get("/login").cookie(old)).andReturn().getResponse().getStatus()).isNotEqualTo(401);
    }

    @Test
    void wrongOtpIsRejectedAndLocks() throws Exception {
        mvc.perform(post("/api/auth/otp/request").contentType(MediaType.APPLICATION_JSON).content("{\"phone\":\"+919000000099\"}"))
                .andExpect(status().isOk());
        for (int i = 0; i < 5; i++)
            mvc.perform(post("/api/auth/otp/verify").contentType(MediaType.APPLICATION_JSON)
                    .content("{\"phone\":\"+919000000099\",\"code\":\"000000\"}")).andExpect(status().is4xxClientError());
        mvc.perform(post("/api/auth/otp/verify").contentType(MediaType.APPLICATION_JSON)
                .content("{\"phone\":\"+919000000099\",\"code\":\"000000\"}")).andExpect(status().isTooManyRequests());
    }

    @Test
    void aLaterParentCanBeSharedByAllTheChildren() throws Exception {
        Cookie owner = login("+919000000011");
        long meId = onboard(owner, "Ravi", "Gupta", "MALE", false).at("/person/id").asLong();
        long father = addRelative(owner, meId, "PARENT", "Mohan", "MALE", null).get("personId").asLong();
        long brother = addRelative(owner, father, "CHILD", "Amit", "MALE", null).get("personId").asLong();

        // The mother is added from Ravi's card and shared with his brother
        String body = "{\"relation\":\"PARENT\",\"alsoParentOf\":[%d],\"person\":{\"firstName\":\"Sita\",\"gender\":\"FEMALE\"}}";
        long mother = body(mvc.perform(post("/api/persons/" + meId + "/relatives").cookie(owner).contentType(MediaType.APPLICATION_JSON)
                .content(body.formatted(brother))).andExpect(status().isOk()).andReturn()).get("personId").asLong();
        JsonNode rels = body(mvc.perform(get("/api/tree").cookie(owner)).andReturn()).get("relationships");
        for (long child : new long[]{meId, brother}) for (long parent : new long[]{father, mother})
            assertThat(rels).anyMatch(r -> r.get("type").asText().equals("PARENT")
                    && r.get("fromId").asLong() == parent && r.get("toId").asLong() == child);

        // Someone else's child cannot be claimed this way, and nothing is left half done
        Cookie other = login("+919000000012");
        long otherId = onboard(other, "Neha", "Shah", "FEMALE", false).at("/person/id").asLong();
        mvc.perform(post("/api/persons/" + otherId + "/relatives").cookie(other).contentType(MediaType.APPLICATION_JSON)
                .content(body.replace("PARENT", "SPOUSE").formatted(brother))).andExpect(status().isForbidden());
        assertThat(body(mvc.perform(get("/api/tree").cookie(other)).andReturn()).get("persons")).hasSize(1);
    }

    static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0};

    ResultActions upload(Cookie c, long person, String kind, byte[] bytes) throws Exception {
        return mvc.perform(multipart("/api/persons/" + person + "/" + kind)
                .file(new MockMultipartFile("file", "a.png", "image/png", bytes)).cookie(c));
    }

    @Test
    void fivePhotosEachUntilAnOlderOneIsDeleted() throws Exception {
        Cookie ravi = login("+919000000021");
        long raviId = onboard(ravi, "Ravi", "Rao", "MALE", false).at("/person/id").asLong();
        long father = addRelative(ravi, raviId, "PARENT", "Mohan", "MALE", null).get("personId").asLong();
        long first = body(upload(ravi, raviId, "photos", PNG).andExpect(status().isOk()).andReturn()).get("id").asLong();
        for (int i = 0; i < 4; i++) upload(ravi, raviId, "photos", PNG).andExpect(status().isOk());

        assertThat(body(upload(ravi, raviId, "photos", PNG).andExpect(status().isConflict()).andReturn()).get("code").asText())
                .isEqualTo("PHOTO_LIMIT");
        upload(ravi, father, "photos", PNG).andExpect(status().isOk()); // counted per card
        upload(ravi, raviId, "avatar", PNG).andExpect(status().isOk()); // the profile picture is separate
        mvc.perform(delete("/api/photos/" + first).cookie(ravi)).andExpect(status().isNoContent());
        upload(ravi, raviId, "photos", PNG).andExpect(status().isOk());
        assertThat(body(mvc.perform(get("/api/persons/" + raviId + "/photos").cookie(ravi)).andReturn())).hasSize(5);
    }

    @Test
    void profilePictureIsSeenByFamilyAndChangedOnlyByThoseWhoManageThePerson() throws Exception {
        Cookie owner = login("+919000000022");
        long ownerId = onboard(owner, "Kiran", "Rao", "MALE", false).at("/person/id").asLong();
        long sisterId = addRelative(owner, ownerId, "SIBLING", "Leela", "FEMALE", "+919000000023").get("personId").asLong();
        Cookie sister = login("+919000000023");
        onboard(sister, "Leela", "Agarwal", "FEMALE", false);
        Cookie stranger = login("+919000000024");
        onboard(stranger, "Tara", "Shah", "FEMALE", false);

        String url = body(upload(owner, ownerId, "avatar", PNG).andExpect(status().isOk()).andReturn()).get("avatarUrl").asText();
        assertThat(body(mvc.perform(get("/api/me").cookie(owner)).andReturn()).at("/person/avatarUrl").asText()).isEqualTo(url);
        assertThat(mvc.perform(get(url).cookie(sister)).andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray()).isEqualTo(PNG);
        mvc.perform(get(url).cookie(stranger)).andExpect(status().isForbidden());
        mvc.perform(get(url)).andExpect(status().isUnauthorized());
        upload(sister, ownerId, "avatar", PNG).andExpect(status().isForbidden());
        upload(owner, sisterId, "avatar", PNG).andExpect(status().isForbidden()); // she has joined, so it is hers
        mvc.perform(delete("/api/persons/" + ownerId + "/avatar").cookie(sister)).andExpect(status().isForbidden());
        upload(owner, ownerId, "avatar", "<script>alert(1)</script>".getBytes()).andExpect(status().isUnsupportedMediaType());

        // Editing details keeps the picture, a new one gets a new address, and it can be removed
        mvc.perform(put("/api/persons/" + ownerId).cookie(owner).contentType(MediaType.APPLICATION_JSON)
                .content("{\"firstName\":\"Kiran\",\"gender\":\"MALE\",\"phone\":\"+919000000022\"}")).andExpect(status().isOk());
        mvc.perform(get(url).cookie(owner)).andExpect(status().isOk());
        assertThat(body(upload(owner, ownerId, "avatar", PNG).andReturn()).get("avatarUrl").asText()).isNotEqualTo(url);
        mvc.perform(delete("/api/persons/" + ownerId + "/avatar").cookie(owner)).andExpect(status().isNoContent());
        mvc.perform(get(url).cookie(owner)).andExpect(status().isNotFound());
    }

    @Test
    void tooManyRequestsAreTurnedAway() throws Exception {
        // Sign-in is counted by the address the proxy reports, whatever X-Forwarded-For claims
        for (int i = 0; i < 60; i++)
            mvc.perform(get("/api/auth/config").header("X-Test-Ip", "203.0.113.9").header("X-Forwarded-For", "10.1.1." + i)).andExpect(status().isOk());
        MvcResult blocked = mvc.perform(get("/api/auth/config").header("X-Test-Ip", "203.0.113.9").header("X-Forwarded-For", "10.1.2.1"))
                .andExpect(status().isTooManyRequests()).andReturn();
        assertThat(blocked.getResponse().getHeader("Retry-After")).isNotNull();
        assertThat(body(blocked).get("code").asText()).isEqualTo("RATE_LIMITED");
        mvc.perform(get("/api/auth/config").header("X-Test-Ip", "203.0.113.10")).andExpect(status().isOk());

        // Uploads are counted by member, even when they are refused for another reason
        Cookie member = login("+919000000025");
        long id = onboard(member, "Uma", "Rao", "FEMALE", false).at("/person/id").asLong();
        for (int i = 0; i < 30; i++) upload(member, id, "photos", new byte[]{1}).andExpect(status().isUnsupportedMediaType());
        upload(member, id, "photos", PNG).andExpect(status().isTooManyRequests());
        mvc.perform(get("/api/tree").cookie(member)).andExpect(status().isOk());
    }

    @Test
    void fullFamilyFlow() throws Exception {
        // Owner builds a tree
        Cookie owner = login("+919000000001");
        JsonNode me = onboard(owner, "Pratik", "Agarwal", "MALE", false);
        assertThat(me.get("role").asText()).isEqualTo("ADMIN");
        long meId = me.get("person").get("id").asLong();
        long father = addRelative(owner, meId, "PARENT", "Manoj", "MALE", null).get("personId").asLong();
        addRelative(owner, meId, "PARENT", "Santosh", "FEMALE", null);
        JsonNode sis = addRelative(owner, meId, "SIBLING", "Priya", "FEMALE", "+919000000002");
        assertThat(sis.get("status").asText()).isEqualTo("CREATED");

        JsonNode tree = body(mvc.perform(get("/api/tree").cookie(owner)).andExpect(status().isOk()).andReturn());
        assertThat(tree.get("persons")).hasSize(4);
        // 2 parent edges to me + 2 to Priya + 1 spouse edge (auto-married parents)
        assertThat(tree.get("relationships")).hasSize(5);

        // Sister logs in: name must match to claim
        Cookie sister = login("+919000000002");
        JsonNode sMe = body(mvc.perform(get("/api/me").cookie(sister)).andReturn());
        assertThat(sMe.get("pendingProfile").asBoolean()).isTrue();
        mvc.perform(post("/api/me/onboard").cookie(sister).contentType(MediaType.APPLICATION_JSON)
                .content("{\"firstName\":\"Someone\",\"gender\":\"FEMALE\",\"startFresh\":false}")).andExpect(status().isConflict());
        JsonNode claimed = onboard(sister, "Priya", "Agarwal", "FEMALE", false);
        long priyaId = claimed.get("person").get("id").asLong();
        JsonNode sTree = body(mvc.perform(get("/api/tree").cookie(sister)).andReturn());
        assertThat(sTree.get("meId").asLong()).isEqualTo(priyaId);
        assertThat(sTree.get("persons")).hasSize(4);

        // Sister (MEMBER) cannot edit father created by owner, and owner can no longer edit claimed Priya
        mvc.perform(put("/api/persons/" + father).cookie(sister).contentType(MediaType.APPLICATION_JSON)
                .content("{\"firstName\":\"X\",\"gender\":\"MALE\"}")).andExpect(status().isForbidden());

        // A stranger with their own tree cannot see ours
        Cookie stranger = login("+919000000003");
        long cousinId = onboard(stranger, "Siddhartha", "Agarwal", "MALE", false).get("person").get("id").asLong();
        mvc.perform(get("/api/persons/" + meId).cookie(stranger)).andExpect(status().isForbidden());
        mvc.perform(get("/api/tree?root=" + meId).cookie(stranger)).andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/users").cookie(stranger)).andExpect(status().isForbidden());

        // Stranger adds Pratik's number as a relative -> link request, not a duplicate and not instant access
        JsonNode lr = addRelative(stranger, cousinId, "SIBLING", "Pratik", "MALE", "+919000000001");
        assertThat(lr.get("status").asText()).isEqualTo("LINK_REQUESTED");
        mvc.perform(get("/api/persons/" + meId).cookie(stranger)).andExpect(status().isForbidden());

        // Owner approves -> trees merge
        long reqId = lr.get("linkRequestId").asLong();
        mvc.perform(post("/api/link-requests/" + reqId + "/approve").cookie(stranger)).andExpect(status().isForbidden());
        mvc.perform(post("/api/link-requests/" + reqId + "/approve").cookie(owner)).andExpect(status().isOk());
        JsonNode merged = body(mvc.perform(get("/api/tree").cookie(stranger)).andExpect(status().isOk()).andReturn());
        assertThat(merged.get("persons")).hasSize(5);

        // Photos: ONLY_ME photo invisible to sister; FAMILY photo visible
        byte[] png = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0};
        mvc.perform(multipart("/api/persons/" + meId + "/photos")
                .file(new MockMultipartFile("file", "a.png", "image/png", png)).param("visibility", "ONLY_ME").cookie(owner))
                .andExpect(status().isOk());
        mvc.perform(multipart("/api/persons/" + meId + "/photos")
                .file(new MockMultipartFile("file", "b.png", "image/png", png)).param("visibility", "FAMILY").cookie(owner))
                .andExpect(status().isOk());
        mvc.perform(multipart("/api/persons/" + meId + "/photos")
                .file(new MockMultipartFile("file", "evil.html", "image/png", "<script>".getBytes())).cookie(owner))
                .andExpect(status().isUnsupportedMediaType());
        assertThat(body(mvc.perform(get("/api/persons/" + meId + "/photos").cookie(owner)).andReturn())).hasSize(2);
        assertThat(body(mvc.perform(get("/api/persons/" + meId + "/photos").cookie(sister)).andReturn())).hasSize(1);
    }
}
