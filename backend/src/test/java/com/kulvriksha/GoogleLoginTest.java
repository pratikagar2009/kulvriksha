package com.kulvriksha;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.time.Instant;
import java.util.Date;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Google-only sign-in, with a local key server standing in for Google's. */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@ActiveProfiles("dev")
@TestPropertySource(properties = {
        "app.seed.demo=false", "app.sms.provider=none", "app.storage.local-dir=target/test-uploads",
        "app.google.client-id=" + GoogleLoginTest.CLIENT, "app.admin-emails=Owner@Example.com"
})
class GoogleLoginTest {
    static final String CLIENT = "test.apps.googleusercontent.com";
    static final RSAKey GOOGLE = key(), IMPOSTOR = key();

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> pg = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;

    static RSAKey key() {
        try {
            return new RSAKeyGenerator(2048).keyID("k1").generate();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @DynamicPropertySource
    static void googleKeys(DynamicPropertyRegistry r) throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        byte[] body = new JWKSet(GOOGLE.toPublicJWK()).toString().getBytes();
        server.createContext("/certs", x -> {
            x.getResponseHeaders().add("Content-Type", "application/json");
            x.sendResponseHeaders(200, body.length);
            x.getResponseBody().write(body);
            x.close();
        });
        server.start();
        r.add("app.google.jwks-uri", () -> "http://localhost:" + server.getAddress().getPort() + "/certs");
    }

    static JWTClaimsSet.Builder claims(String sub, String email) {
        return new JWTClaimsSet.Builder().issuer("https://accounts.google.com").audience(CLIENT).subject(sub)
                .claim("email", email).claim("email_verified", true)
                .issueTime(new Date()).expirationTime(Date.from(Instant.now().plusSeconds(3600)));
    }

    ResultActions signIn(JWTClaimsSet.Builder claims, RSAKey key) throws Exception {
        SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID("k1").build(), claims.build());
        jwt.sign(new RSASSASigner(key));
        return mvc.perform(post("/api/auth/google").contentType(MediaType.APPLICATION_JSON)
                .content("{\"credential\":\"" + jwt.serialize() + "\"}"));
    }

    Cookie login(String sub, String email) throws Exception {
        return signIn(claims(sub, email), GOOGLE).andExpect(status().isOk()).andReturn().getResponse().getCookie("KV_SESSION");
    }

    ResultActions send(Cookie c, String path, String body) throws Exception {
        return mvc.perform(post(path).cookie(c).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    JsonNode read(ResultActions r) throws Exception {
        return json.readTree(r.andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    @Test
    void refusesTokensThatAreNotGenuine() throws Exception {
        signIn(claims("x", "x@example.com"), IMPOSTOR).andExpect(status().isUnauthorized());
        signIn(claims("x", "x@example.com").audience("other.apps.googleusercontent.com"), GOOGLE).andExpect(status().isUnauthorized());
        signIn(claims("x", "x@example.com").issuer("https://evil.example"), GOOGLE).andExpect(status().isUnauthorized());
        signIn(claims("x", "x@example.com").expirationTime(Date.from(Instant.now().minusSeconds(600))), GOOGLE).andExpect(status().isUnauthorized());
        signIn(claims("x", "x@example.com").claim("email_verified", false), GOOGLE).andExpect(status().isUnauthorized());
    }

    long join(Cookie c, String first, boolean fresh) throws Exception {
        return read(send(c, "/api/me/onboard", "{\"firstName\":\"" + first + "\",\"gender\":\"MALE\",\"startFresh\":" + fresh + "}"))
                .at("/person/id").asLong();
    }

    JsonNode add(Cookie c, long to, String relation, String first, String email) throws Exception {
        return read(send(c, "/api/persons/" + to + "/relatives", "{\"relation\":\"" + relation + "\",\"person\":{\"firstName\":\"" + first
                + "\",\"gender\":\"MALE\"" + (email == null ? "" : ",\"email\":\"" + email + "\"") + "}}"));
    }

    @Test
    void addingAnEmailLaterConnectsToTheSameMember() throws Exception {
        Cookie asha = login("g-asha", "asha@example.com");
        long ashaId = join(asha, "Asha", false);
        Cookie chetan = login("g-chetan", "chetan@example.com");
        long card = add(chetan, join(chetan, "Chetan", false), "PARENT", "Asha", null).get("personId").asLong();

        String edit = mvc.perform(put("/api/persons/" + card).cookie(chetan).contentType(MediaType.APPLICATION_JSON)
                .content("{\"firstName\":\"Asha\",\"gender\":\"MALE\",\"email\":\"asha@example.com\"}"))
                .andExpect(status().isConflict()).andReturn().getResponse().getContentAsString();
        assertThat(json.readTree(edit).get("code").asText()).isEqualTo("CONTACT_ELSEWHERE");
        long request = read(send(chetan, "/api/persons/" + card + "/same-as", "{\"email\":\"asha@example.com\"}")).get("linkRequestId").asLong();

        // Nothing is shared until Asha agrees, and Chetan cannot agree on her behalf
        mvc.perform(get("/api/persons/" + ashaId).cookie(chetan)).andExpect(status().isForbidden());
        send(chetan, "/api/link-requests/" + request + "/approve", "{}").andExpect(status().isForbidden());
        send(asha, "/api/link-requests/" + request + "/approve", "{}").andExpect(status().isOk());

        JsonNode tree = read(mvc.perform(get("/api/tree").cookie(chetan)));
        assertThat(tree.get("persons")).hasSize(2).anyMatch(p -> p.get("id").asLong() == ashaId);
        assertThat(tree.get("relationships")).hasSize(1);
        assertThat(read(mvc.perform(get("/api/tree").cookie(asha))).get("persons")).hasSize(2);
    }

    @Test
    void anEmailMeansTheMemberWhoSignsInWithItNotAnOlderCard() throws Exception {
        Cookie dev = login("g-dev", "dev@example.com");
        add(dev, join(dev, "Dev", false), "CHILD", "Nikhil", "nikhil@example.com");
        Cookie nikhil = login("g-nikhil", "nikhil@example.com");
        long nikhilId = join(nikhil, "Nick", true);
        Cookie esha = login("g-esha", "esha@example.com");
        add(esha, join(esha, "Esha", false), "SIBLING", "Nikhil", "nikhil@example.com");

        JsonNode waiting = read(mvc.perform(get("/api/link-requests").cookie(nikhil)));
        assertThat(waiting).hasSize(1);
        assertThat(waiting.get(0).get("targetPersonId").asLong()).isEqualTo(nikhilId);
    }

    @Test
    void phoneSignInIsOff() throws Exception {
        mvc.perform(post("/api/auth/otp/request").contentType(MediaType.APPLICATION_JSON).content("{\"phone\":\"+919000000001\"}"))
                .andExpect(status().isForbidden());
        JsonNode cfg = read(mvc.perform(get("/api/auth/config")));
        assertThat(cfg.get("phoneLogin").asBoolean()).isFalse();
        assertThat(cfg.get("googleClientId").asText()).isEqualTo(CLIENT);
    }

    @Test
    void relativesAreMatchedByEmail() throws Exception {
        Cookie owner = login("g-owner", "owner@example.com");
        JsonNode me = read(send(owner, "/api/me/onboard", "{\"firstName\":\"Pratik\",\"gender\":\"MALE\"}"));
        assertThat(me.get("role").asText()).isEqualTo("ADMIN");
        long meId = me.at("/person/id").asLong();
        read(send(owner, "/api/persons/" + meId + "/relatives",
                "{\"relation\":\"SIBLING\",\"person\":{\"firstName\":\"Priya\",\"gender\":\"FEMALE\",\"email\":\"Priya@Example.com\"}}"));

        // Priya signs in: the name must match, then she is in the same tree at the centre
        Cookie priya = login("g-priya", "priya@example.com");
        assertThat(read(mvc.perform(get("/api/me").cookie(priya))).get("pendingProfile").asBoolean()).isTrue();
        send(priya, "/api/me/onboard", "{\"firstName\":\"Someone\",\"gender\":\"FEMALE\"}").andExpect(status().isConflict());
        JsonNode claimed = read(send(priya, "/api/me/onboard", "{\"firstName\":\"Priya\",\"gender\":\"FEMALE\"}"));
        assertThat(claimed.get("role").asText()).isEqualTo("MEMBER");
        JsonNode tree = read(mvc.perform(get("/api/tree").cookie(priya)));
        assertThat(tree.get("meId").asLong()).isEqualTo(claimed.at("/person/id").asLong());
        assertThat(tree.get("persons").toString()).contains("Pratik");

        // Her sign-in email is locked, and a different Google account holding it cannot take over
        mvc.perform(put("/api/persons/" + tree.get("meId")).cookie(owner).contentType(MediaType.APPLICATION_JSON)
                .content("{\"firstName\":\"Priya\",\"gender\":\"FEMALE\",\"email\":\"other@example.com\"}")).andExpect(status().isBadRequest());
        signIn(claims("g-someone-else", "priya@example.com"), GOOGLE).andExpect(status().isConflict());

        // A cousin with a separate tree who adds the owner's email gets a request, not access
        Cookie cousin = login("g-cousin", "cousin@example.com");
        long cousinId = read(send(cousin, "/api/me/onboard", "{\"firstName\":\"Siddhartha\",\"gender\":\"MALE\"}")).at("/person/id").asLong();
        JsonNode lr = read(send(cousin, "/api/persons/" + cousinId + "/relatives",
                "{\"relation\":\"SIBLING\",\"person\":{\"firstName\":\"Pratik\",\"gender\":\"MALE\",\"email\":\"owner@example.com\"}}"));
        assertThat(lr.get("status").asText()).isEqualTo("LINK_REQUESTED");
        mvc.perform(get("/api/persons/" + meId).cookie(cousin)).andExpect(status().isForbidden());
    }
}
