package com.devforge.ai.backend;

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
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "spring.datasource.url=",
                "devforge.nodes.health-check-interval-ms=3600000",
                "devforge.tasks.assignment-check-interval-ms=3600000"
        }
)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class ApiFunctionalTest {

    @LocalServerPort
    int port;

    @Autowired
    ObjectMapper objectMapper;

    private final HttpClient httpClient = HttpClient.newHttpClient();

    @Test
    void healthEndpointReturnsBackendStatus() throws Exception {
        HttpResponse<String> response = send("GET", "/api/health", null);

        assertEquals(200, response.statusCode());
        JsonNode body = objectMapper.readTree(response.body());
        assertEquals("UP", body.get("status").asText());
        assertEquals("DevForge AI Backend", body.get("application").asText());
    }

    @Test
    void workerValidationErrorsReturnFieldErrors() throws Exception {
        HttpResponse<String> response = send("POST", "/api/workers/register", Map.of(
                "name", "",
                "host", "",
                "port", 0,
                "cpuCores", 0,
                "ramGb", 0,
                "vramGb", -1,
                "maxConcurrentTasks", 0
        ));

        assertEquals(400, response.statusCode());
        JsonNode body = objectMapper.readTree(response.body());
        assertEquals("Request validation failed", body.get("error").asText());
        assertTrue(body.get("fieldErrors").has("name"));
        assertTrue(body.get("fieldErrors").has("host"));
        assertTrue(body.get("fieldErrors").has("port"));
    }

    @Test
    void fullWorkerTaskLifecycleWorksThroughRestApi() throws Exception {
        JsonNode worker = objectMapper.readTree(send("POST", "/api/workers/register", Map.of(
                "name", "functional-worker",
                "host", "ai-worker",
                "port", 8001,
                "cpuCores", 4,
                "ramGb", 16,
                "gpu", "NONE",
                "vramGb", 0,
                "supportedModels", java.util.List.of("llama3.2"),
                "currentLoad", 0,
                "maxConcurrentTasks", 1
        )).body());
        String workerId = worker.get("id").asText();

        JsonNode task = objectMapper.readTree(send("POST", "/api/tasks", Map.of(
                "prompt", "Explain Spring Boot",
                "taskType", "CHAT",
                "requestedModel", "llama3.2",
                "conversationMode", "NEW_CHAT"
        )).body());
        String taskId = task.get("id").asText();

        JsonNode assigned = objectMapper.readTree(send("POST", "/api/worker/tasks/next", Map.of(
                "workerId", workerId
        )).body());
        assertEquals(taskId, assigned.get("id").asText());
        assertEquals("ASSIGNED", assigned.get("status").asText());

        JsonNode started = objectMapper.readTree(send("POST", "/api/worker/tasks/" + taskId + "/started", null).body());
        assertEquals("RUNNING", started.get("status").asText());

        JsonNode completed = objectMapper.readTree(send("POST", "/api/worker/tasks/" + taskId + "/completed", Map.of(
                "result", "Spring Boot answer"
        )).body());
        assertEquals("COMPLETED", completed.get("status").asText());
        assertEquals("Spring Boot answer", completed.get("result").asText());

        JsonNode workers = objectMapper.readTree(send("GET", "/api/workers", null).body());
        assertEquals(0, workers.get(0).get("currentLoad").asInt());

        JsonNode loadedTask = objectMapper.readTree(send("GET", "/api/tasks/" + taskId, null).body());
        assertEquals("COMPLETED", loadedTask.get("status").asText());
    }

    @Test
    void workerPollingReturnsNoContentWhenQueueIsEmpty() throws Exception {
        JsonNode worker = objectMapper.readTree(send("POST", "/api/workers/register", Map.of(
                "name", "idle-worker",
                "host", "ai-worker",
                "port", 8001,
                "cpuCores", 4,
                "ramGb", 16,
                "gpu", "NONE",
                "vramGb", 0,
                "supportedModels", java.util.List.of("llama3.2"),
                "currentLoad", 0,
                "maxConcurrentTasks", 1
        )).body());

        HttpResponse<String> response = send("POST", "/api/worker/tasks/next", Map.of(
                "workerId", worker.get("id").asText()
        ));

        assertEquals(204, response.statusCode());
        assertEquals("", response.body());
    }

    @Test
    void missingTaskReturnsNotFoundPayload() throws Exception {
        HttpResponse<String> response = send("GET", "/api/tasks/missing", null);

        assertEquals(404, response.statusCode());
        JsonNode body = objectMapper.readTree(response.body());
        assertTrue(body.get("error").asText().contains("missing"));
    }

    private HttpResponse<String> send(String method, String path, Object body)
            throws IOException, InterruptedException {
        HttpRequest.Builder requestBuilder = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:" + port + path));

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
