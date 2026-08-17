package com.devforge.ai.backend;

import com.devforge.ai.backend.config.ApiKeyFilter;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.annotation.DirtiesContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "spring.datasource.url=",
                "devforge.nodes.health-check-interval-ms=3600000",
                "devforge.tasks.assignment-check-interval-ms=3600000",
                "devforge.security.api-key=" + ApiFunctionalTest.WORKER_API_KEY,
                "devforge.security.jwt-secret=functional-test-signing-secret-long-enough",
                "devforge.security.admin-username=" + ApiFunctionalTest.ADMIN_USERNAME,
                "devforge.security.admin-password=" + ApiFunctionalTest.ADMIN_PASSWORD
        }
)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class ApiFunctionalTest {

    static final String WORKER_API_KEY = "functional-worker-key";
    static final String ADMIN_USERNAME = "functional-admin";
    static final String ADMIN_PASSWORD = "functional-admin-password";

    @LocalServerPort
    int port;

    @Autowired
    ObjectMapper objectMapper;

    private final HttpClient httpClient = HttpClient.newHttpClient();

    @Test
    void healthEndpointIsPublic() throws Exception {
        HttpResponse<String> response = send("GET", "/api/health", null, null);

        assertEquals(200, response.statusCode());
        JsonNode body = objectMapper.readTree(response.body());
        assertEquals("UP", body.get("status").asText());
        assertEquals("DevForge AI Backend", body.get("application").asText());
    }

    @Test
    void protectedEndpointsRejectUnauthenticatedCallers() throws Exception {
        assertEquals(401, send("GET", "/api/tasks", null, null).statusCode());
        assertEquals(401, send("GET", "/api/conversations", null, null).statusCode());
        assertEquals(401, send("GET", "/api/users", null, null).statusCode());
    }

    @Test
    void seededAdminCanLogInAndReadItsOwnProfile() throws Exception {
        String token = loginAsAdmin();

        JsonNode me = objectMapper.readTree(send("GET", "/api/auth/me", null, token).body());

        assertEquals(ADMIN_USERNAME, me.get("username").asText());
        assertEquals("ADMIN", me.get("role").asText());
    }

    @Test
    void loginRejectsWrongPasswordAndUnknownUserIdentically() throws Exception {
        HttpResponse<String> wrongPassword = send("POST", "/api/auth/login", Map.of(
                "username", ADMIN_USERNAME,
                "password", "not-the-password"
        ), null);
        HttpResponse<String> unknownUser = send("POST", "/api/auth/login", Map.of(
                "username", "nobody",
                "password", "irrelevant"
        ), null);

        assertEquals(401, wrongPassword.statusCode());
        assertEquals(401, unknownUser.statusCode());
        // Identical responses, so a caller cannot use login to discover valid usernames.
        assertEquals(wrongPassword.body(), unknownUser.body());
    }

    @Test
    void tamperedTokenIsRejected() throws Exception {
        String token = loginAsAdmin();
        String tampered = token.substring(0, token.length() - 3) + "aaa";

        assertEquals(401, send("GET", "/api/tasks", null, tampered).statusCode());
        assertEquals(401, send("GET", "/api/tasks", null, "not-a-jwt-at-all").statusCode());
    }

    @Test
    void viewerCanReadButCannotSubmitPromptsOrManageWorkers() throws Exception {
        String adminToken = loginAsAdmin();
        createUser(adminToken, "functional-viewer", "viewer-password", "VIEWER");
        String viewerToken = login("functional-viewer", "viewer-password");

        assertEquals(200, send("GET", "/api/tasks", null, viewerToken).statusCode());
        assertEquals(200, send("GET", "/api/conversations", null, viewerToken).statusCode());

        assertEquals(403, send("POST", "/api/tasks", Map.of(
                "prompt", "Should be blocked",
                "taskType", "CHAT",
                "conversationMode", "NEW_CHAT"
        ), viewerToken).statusCode());

        assertEquals(403, send("POST", "/api/workers/register", workerPayload("blocked-worker"), viewerToken)
                .statusCode());
        assertEquals(403, send("GET", "/api/users", null, viewerToken).statusCode());
    }

    @Test
    void operatorCanSubmitPromptsButNotManageWorkersOrUsers() throws Exception {
        String adminToken = loginAsAdmin();
        createUser(adminToken, "functional-operator", "operator-password", "OPERATOR");
        String operatorToken = login("functional-operator", "operator-password");

        assertEquals(201, send("POST", "/api/tasks", Map.of(
                "prompt", "Operators may ask questions",
                "taskType", "CHAT",
                "conversationMode", "NEW_CHAT"
        ), operatorToken).statusCode());

        assertEquals(403, send("POST", "/api/workers/register", workerPayload("blocked-worker"), operatorToken)
                .statusCode());
        assertEquals(403, send("GET", "/api/users", null, operatorToken).statusCode());
    }

    @Test
    void adminCanManageUsersAndCannotRemoveTheLastAdmin() throws Exception {
        String adminToken = loginAsAdmin();

        assertEquals(201, createUser(adminToken, "functional-extra", "extra-password", "VIEWER").statusCode());
        assertEquals(409, createUser(adminToken, "functional-extra", "extra-password", "VIEWER").statusCode());

        JsonNode users = objectMapper.readTree(send("GET", "/api/users", null, adminToken).body());
        assertTrue(users.size() >= 2);

        assertEquals(200, send("PATCH", "/api/users/functional-extra/role", Map.of(
                "role", "OPERATOR"
        ), adminToken).statusCode());

        assertEquals(204, send("DELETE", "/api/users/functional-extra", null, adminToken).statusCode());
        assertEquals(404, send("DELETE", "/api/users/functional-extra", null, adminToken).statusCode());

        // Removing the only remaining admin would lock everyone out of user management.
        assertEquals(409, send("DELETE", "/api/users/" + ADMIN_USERNAME, null, adminToken).statusCode());
        assertEquals(409, send("PATCH", "/api/users/" + ADMIN_USERNAME + "/role", Map.of(
                "role", "VIEWER"
        ), adminToken).statusCode());
    }

    @Test
    void workerValidationErrorsReturnFieldErrors() throws Exception {
        String adminToken = loginAsAdmin();

        HttpResponse<String> response = send("POST", "/api/workers/register", Map.of(
                "name", "",
                "host", "",
                "port", 0,
                "cpuCores", 0,
                "ramGb", 0,
                "vramGb", -1,
                "maxConcurrentTasks", 0
        ), adminToken);

        assertEquals(400, response.statusCode());
        JsonNode body = objectMapper.readTree(response.body());
        assertEquals("Request validation failed", body.get("error").asText());
        assertTrue(body.get("fieldErrors").has("name"));
        assertTrue(body.get("fieldErrors").has("host"));
        assertTrue(body.get("fieldErrors").has("port"));
    }

    @Test
    void fullWorkerTaskLifecycleWorksThroughRestApi() throws Exception {
        String adminToken = loginAsAdmin();

        JsonNode worker = objectMapper.readTree(
                send("POST", "/api/workers/register", workerPayload("functional-worker"), adminToken).body());
        String workerId = worker.get("id").asText();

        JsonNode task = objectMapper.readTree(send("POST", "/api/tasks", Map.of(
                "prompt", "Explain Spring Boot",
                "taskType", "CHAT",
                "requestedModel", "llama3.2",
                "conversationMode", "NEW_CHAT"
        ), adminToken).body());
        String taskId = task.get("id").asText();

        // The worker polls with its shared API key, not a user token.
        JsonNode assigned = objectMapper.readTree(sendAsWorker("POST", "/api/worker/tasks/next", Map.of(
                "workerId", workerId
        )).body());
        assertEquals(taskId, assigned.get("id").asText());
        assertEquals("ASSIGNED", assigned.get("status").asText());

        JsonNode started = objectMapper.readTree(
                sendAsWorker("POST", "/api/worker/tasks/" + taskId + "/started", null).body());
        assertEquals("RUNNING", started.get("status").asText());

        JsonNode completed = objectMapper.readTree(
                sendAsWorker("POST", "/api/worker/tasks/" + taskId + "/completed", Map.of(
                        "result", "Spring Boot answer"
                )).body());
        assertEquals("COMPLETED", completed.get("status").asText());
        assertEquals("Spring Boot answer", completed.get("result").asText());

        JsonNode workers = objectMapper.readTree(send("GET", "/api/workers", null, adminToken).body());
        assertEquals(0, workers.get(0).get("currentLoad").asInt());

        JsonNode loadedTask = objectMapper.readTree(send("GET", "/api/tasks/" + taskId, null, adminToken).body());
        assertEquals("COMPLETED", loadedTask.get("status").asText());
    }

    @Test
    void workerEndpointsRequireTheApiKey() throws Exception {
        HttpResponse<String> withoutKey = send("POST", "/api/worker/tasks/next", Map.of(
                "workerId", "any-worker"
        ), null);

        assertEquals(401, withoutKey.statusCode());
        assertTrue(withoutKey.body().contains("Missing or invalid API key"));
    }

    @Test
    void theWorkerCanRegisterHeartbeatAndReadConversationsWithOnlyItsApiKey() throws Exception {
        // The worker has no user account, so every call it makes must succeed on the API key
        // alone. These mirror /api/workers/** and /api/conversations/**, which require a login.
        JsonNode worker = objectMapper.readTree(
                sendAsWorker("POST", "/api/worker/register", workerPayload("self-registering-worker")).body());
        String workerId = worker.get("id").asText();

        assertEquals(200, sendAsWorker("POST", "/api/worker/heartbeat/" + workerId, null).statusCode());

        String adminToken = loginAsAdmin();
        JsonNode task = objectMapper.readTree(send("POST", "/api/tasks", Map.of(
                "prompt", "Give the worker something to read back",
                "taskType", "CHAT",
                "conversationMode", "NEW_CHAT"
        ), adminToken).body());
        String conversationId = task.get("conversationId").asText();

        JsonNode conversation = objectMapper.readTree(
                sendAsWorker("GET", "/api/worker/conversations/" + conversationId, null).body());

        assertEquals(conversationId, conversation.get("id").asText());
        assertEquals(1, conversation.get("tasks").size());
    }

    @Test
    void theWorkerServiceEndpointsAreClosedToUnauthenticatedCallers() throws Exception {
        assertEquals(401, send("POST", "/api/worker/register", workerPayload("no-key"), null).statusCode());
        assertEquals(401, send("POST", "/api/worker/heartbeat/any", null, null).statusCode());
        assertEquals(401, send("GET", "/api/worker/conversations/any", null, null).statusCode());
    }

    @Test
    void workerPollingReturnsNoContentWhenQueueIsEmpty() throws Exception {
        String adminToken = loginAsAdmin();

        JsonNode worker = objectMapper.readTree(
                send("POST", "/api/workers/register", workerPayload("idle-worker"), adminToken).body());

        HttpResponse<String> response = sendAsWorker("POST", "/api/worker/tasks/next", Map.of(
                "workerId", worker.get("id").asText()
        ));

        assertEquals(204, response.statusCode());
        assertEquals("", response.body());
    }

    @Test
    void missingTaskReturnsNotFoundPayload() throws Exception {
        String adminToken = loginAsAdmin();

        HttpResponse<String> response = send("GET", "/api/tasks/missing", null, adminToken);

        assertEquals(404, response.statusCode());
        JsonNode body = objectMapper.readTree(response.body());
        assertTrue(body.get("error").asText().contains("missing"));
    }

    private Map<String, Object> workerPayload(String name) {
        return Map.of(
                "name", name,
                "host", "ai-worker",
                "port", 8001,
                "cpuCores", 4,
                "ramGb", 16,
                "gpu", "NONE",
                "vramGb", 0,
                "supportedModels", List.of("llama3.2"),
                "currentLoad", 0,
                "maxConcurrentTasks", 1
        );
    }

    private String loginAsAdmin() throws Exception {
        return login(ADMIN_USERNAME, ADMIN_PASSWORD);
    }

    private String login(String username, String password) throws Exception {
        HttpResponse<String> response = send("POST", "/api/auth/login", Map.of(
                "username", username,
                "password", password
        ), null);

        assertEquals(200, response.statusCode(), "Login failed for " + username);

        return objectMapper.readTree(response.body()).get("token").asText();
    }

    private HttpResponse<String> createUser(String adminToken, String username, String password, String role)
            throws Exception {
        return send("POST", "/api/users", Map.of(
                "username", username,
                "password", password,
                "role", role
        ), adminToken);
    }

    private HttpResponse<String> sendAsWorker(String method, String path, Object body)
            throws IOException, InterruptedException {
        return send(method, path, body, null, ApiKeyFilter.API_KEY_HEADER, WORKER_API_KEY);
    }

    private HttpResponse<String> send(String method, String path, Object body, String token)
            throws IOException, InterruptedException {
        return send(method, path, body, token, null, null);
    }

    private HttpResponse<String> send(
            String method,
            String path,
            Object body,
            String token,
            String extraHeaderName,
            String extraHeaderValue
    ) throws IOException, InterruptedException {
        HttpRequest.Builder requestBuilder = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:" + port + path));

        if (token != null) {
            requestBuilder.header("Authorization", "Bearer " + token);
        }

        if (extraHeaderName != null) {
            requestBuilder.header(extraHeaderName, extraHeaderValue);
        }

        if (body == null) {
            requestBuilder.method(method, HttpRequest.BodyPublishers.noBody());
        } else {
            requestBuilder
                    .header("Content-Type", "application/json")
                    .method(method, HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(body)));
        }

        return httpClient.send(requestBuilder.build(), HttpResponse.BodyHandlers.ofString());
    }
}
