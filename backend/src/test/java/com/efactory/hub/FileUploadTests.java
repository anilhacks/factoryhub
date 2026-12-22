package com.efactory.hub;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Resumable uploads straight to storage and download links (ST-03.1, ST-03.2), against the local
 * S3-compatible container from docker/compose.yaml.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"local", "test"})
class FileUploadTests {

    private static final int MB = 1024 * 1024;
    private final HttpClient http = HttpClient.newHttpClient();

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    JsonMapper json;

    @Test
    void uploadsInPartsResumesAndDownloadsWithALoggedShortLivedLink() throws Exception {
        UUID tenant = UUID.randomUUID();
        RequestPostProcessor customer = TestUsers.companyUser(UUID.randomUUID(), tenant, "CUSTOMER", "company:edit");
        byte[] content = pdf(5 * MB + 1234);

        MvcResult started = mvc.perform(post("/api/v1/files/uploads").with(customer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("purpose", "CUSTOMER_KYC", "fileName", "C:\\docs\\gst.pdf",
                                "contentType", "application/pdf", "sizeBytes", content.length))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.partCount").value(2))
                .andExpect(jsonPath("$.fileName").value("gst.pdf"))
                .andReturn();
        String fileId = JsonPath.read(started.getResponse().getContentAsString(), "$.fileId");
        int partSize = ((Number) JsonPath.read(started.getResponse().getContentAsString(), "$.partSize")).intValue();

        // Part 2 first, then "the connection drops": the server reports which part arrived.
        putPart(customer, fileId, 2, Arrays.copyOfRange(content, partSize, content.length));
        mvc.perform(post("/api/v1/files/uploads/" + fileId + "/complete").with(customer))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("UPLOAD_INCOMPLETE"));
        mvc.perform(get("/api/v1/files/uploads/" + fileId).with(customer))
                .andExpect(jsonPath("$.uploadedParts", org.hamcrest.Matchers.contains(2)));

        // A part whose bytes do not match the declared checksum is refused by storage.
        int refused = putPartRaw(customer, fileId, 1, Arrays.copyOfRange(content, 0, partSize),
                sha256(new byte[] {1, 2, 3}));
        assertThat(refused).isGreaterThanOrEqualTo(400);

        putPart(customer, fileId, 1, Arrays.copyOfRange(content, 0, partSize));
        mvc.perform(post("/api/v1/files/uploads/" + fileId + "/complete").with(customer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sizeBytes").value(content.length));

        // Another company cannot download it, and is told it does not exist.
        RequestPostProcessor stranger = TestUsers.companyUser(UUID.randomUUID(), UUID.randomUUID(), "CUSTOMER",
                "company:edit");
        mvc.perform(post("/api/v1/files/" + fileId + "/download-url").with(stranger))
                .andExpect(status().isNotFound());

        // The owner and a KYC reviewer can; each link is logged.
        MvcResult link = mvc.perform(post("/api/v1/files/" + fileId + "/download-url").with(customer))
                .andExpect(status().isOk()).andReturn();
        String url = JsonPath.read(link.getResponse().getContentAsString(), "$.url");
        HttpResponse<byte[]> download = http.send(HttpRequest.newBuilder(URI.create(url)).GET().build(),
                HttpResponse.BodyHandlers.ofByteArray());
        assertThat(download.statusCode()).isEqualTo(200);
        assertThat(download.body()).isEqualTo(content);
        assertThat(download.headers().firstValue("Content-Disposition").orElse("")).contains("gst.pdf");

        mvc.perform(post("/api/v1/files/" + fileId + "/download-url")
                        .with(TestUsers.staff(UUID.randomUUID(), "FACTORY_HUB_SALES", "kyc:review")))
                .andExpect(status().isOk());
        assertThat(jdbc.queryForObject("select count(*) from docs.file_access_log where file_id = ?::uuid",
                Integer.class, fileId)).isEqualTo(2);
    }

    @Test
    void refusesWrongTypesOversizedFilesAndContentThatDoesNotMatchItsType() throws Exception {
        RequestPostProcessor customer = TestUsers.companyUser(UUID.randomUUID(), UUID.randomUUID(), "CUSTOMER",
                "company:edit");
        mvc.perform(post("/api/v1/files/uploads").with(customer).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("purpose", "CUSTOMER_KYC", "fileName", "a.exe",
                                "contentType", "application/x-msdownload", "sizeBytes", 10))))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.code").value("FILE_TYPE_NOT_ALLOWED"));
        mvc.perform(post("/api/v1/files/uploads").with(customer).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("purpose", "CUSTOMER_KYC", "fileName", "big.pdf",
                                "contentType", "application/pdf", "sizeBytes", 21L * MB))))
                .andExpect(status().isPayloadTooLarge())
                .andExpect(jsonPath("$.code").value("FILE_TOO_LARGE"));
        // Vendors cannot upload customer KYC files.
        mvc.perform(post("/api/v1/files/uploads")
                        .with(TestUsers.companyUser(UUID.randomUUID(), UUID.randomUUID(), "VENDOR", "company:edit"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("purpose", "CUSTOMER_KYC", "fileName", "a.pdf",
                                "contentType", "application/pdf", "sizeBytes", 10))))
                .andExpect(status().isForbidden());

        byte[] notAPdf = "MZ this is really a program".getBytes();
        MvcResult started = mvc.perform(post("/api/v1/files/uploads").with(customer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("purpose", "CUSTOMER_KYC", "fileName", "renamed.pdf",
                                "contentType", "application/pdf", "sizeBytes", notAPdf.length))))
                .andExpect(status().isCreated()).andReturn();
        String fileId = JsonPath.read(started.getResponse().getContentAsString(), "$.fileId");
        putPart(customer, fileId, 1, notAPdf);
        mvc.perform(post("/api/v1/files/uploads/" + fileId + "/complete").with(customer))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("FILE_CONTENT_MISMATCH"));
        mvc.perform(post("/api/v1/files/" + fileId + "/download-url").with(customer))
                .andExpect(status().isNotFound());
    }

    @Test
    void anUnfinishedUploadCanBeCancelled() throws Exception {
        RequestPostProcessor customer = TestUsers.companyUser(UUID.randomUUID(), UUID.randomUUID(), "CUSTOMER",
                "company:edit");
        MvcResult started = mvc.perform(post("/api/v1/files/uploads").with(customer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("purpose", "CUSTOMER_KYC", "fileName", "a.png",
                                "contentType", "image/png", "sizeBytes", 100))))
                .andExpect(status().isCreated()).andReturn();
        String fileId = JsonPath.read(started.getResponse().getContentAsString(), "$.fileId");
        mvc.perform(delete("/api/v1/files/uploads/" + fileId).with(customer)).andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/files/uploads/" + fileId).with(customer))
                .andExpect(jsonPath("$.status").value("ABORTED"));
    }

    /** Uploads a part the way the web app does: SHA-256 first, then PUT to the presigned URL. */
    void putPart(RequestPostProcessor user, String fileId, int partNumber, byte[] bytes) throws Exception {
        int status = putPartRaw(user, fileId, partNumber, bytes, sha256(bytes));
        assertThat(status).as("PUT part %d", partNumber).isEqualTo(200);
    }

    @SuppressWarnings("unchecked")
    int putPartRaw(RequestPostProcessor user, String fileId, int partNumber, byte[] bytes, String checksum)
            throws Exception {
        MvcResult presigned = mvc.perform(post("/api/v1/files/uploads/" + fileId + "/parts").with(user)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("partNumber", partNumber, "sha256", checksum))))
                .andExpect(status().isOk()).andReturn();
        String body = presigned.getResponse().getContentAsString();
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(JsonPath.read(body, "$.url")))
                .PUT(HttpRequest.BodyPublishers.ofByteArray(bytes));
        ((Map<String, String>) JsonPath.read(body, "$.headers")).forEach(request::header);
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString()).statusCode();
    }

    static String sha256(byte[] bytes) throws Exception {
        return Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-256").digest(bytes));
    }

    static byte[] pdf(int size) {
        byte[] bytes = new byte[size];
        new java.util.Random(42).nextBytes(bytes);
        System.arraycopy("%PDF-1.7\n".getBytes(), 0, bytes, 0, 9);
        return bytes;
    }

    /** JWTs for test callers, shaped like the ones the platform issues. */
    static final class TestUsers {

        private TestUsers() {
        }

        static RequestPostProcessor companyUser(UUID userId, UUID tenantId, String audience, String... permissions) {
            return jwt().jwt(token -> token.subject(userId.toString()).claim("tenant", tenantId.toString())
                            .claim("aud_type", audience))
                    .authorities(authorities(audience + "_SUPER_ADMIN", permissions));
        }

        static RequestPostProcessor staff(UUID userId, String role, String... permissions) {
            return jwt().jwt(token -> token.subject(userId.toString()).claim("aud_type", "FACTORY_HUB"))
                    .authorities(authorities(role, permissions));
        }

        private static SimpleGrantedAuthority[] authorities(String role, String... permissions) {
            List<SimpleGrantedAuthority> authorities = new java.util.ArrayList<>();
            authorities.add(new SimpleGrantedAuthority("ROLE_" + role));
            for (String permission : permissions) {
                authorities.add(new SimpleGrantedAuthority("PERM_" + permission));
            }
            return authorities.toArray(new SimpleGrantedAuthority[0]);
        }
    }
}
