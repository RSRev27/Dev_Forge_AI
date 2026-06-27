package com.devforge.ai.backend.client;

import com.devforge.ai.backend.model.AiTask;
import com.devforge.ai.backend.model.WorkerNode;
import com.devforge.ai.backend.model.WorkerStatus;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AiWorkerClientTest {

    @Test
    void processTaskPostsToWorkerRunOnceEndpoint() throws Exception {
        AtomicReference<String> requestedPath = new AtomicReference<>();
        HttpServer server = HttpServer.create(new InetSocketAddress(0), 0);
        server.createContext("/worker/run-once/worker-1", exchange -> {
            requestedPath.set(exchange.getRequestURI().getPath());
            byte[] body = "{\"result\":\"done\"}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();

        try {
            WorkerNode worker = worker(server.getAddress().getPort());
            AiTask task = new AiTask("prompt", "CHAT", null, null, null, "NEW_CHAT");

            AiWorkerClient.AiWorkerResponse response = new AiWorkerClient().processTask(worker, task);

            assertEquals("/worker/run-once/worker-1", requestedPath.get());
            assertEquals("done", response.result());
        } finally {
            server.stop(0);
        }
    }

    @Test
    void requestAndResponseRecordsExposeValues() {
        AiWorkerClient.AiWorkerRequest request = new AiWorkerClient.AiWorkerRequest("task-1", "prompt", "CHAT");
        AiWorkerClient.AiWorkerResponse response = new AiWorkerClient.AiWorkerResponse("answer");

        assertEquals("task-1", request.taskId());
        assertEquals("prompt", request.prompt());
        assertEquals("CHAT", request.taskType());
        assertEquals("answer", response.result());
    }

    private WorkerNode worker(int port) {
        WorkerNode worker = new WorkerNode();
        worker.setId("worker-1");
        worker.setName("worker");
        worker.setHost("localhost");
        worker.setPort(port);
        worker.setCpuCores(4);
        worker.setRamGb(8);
        worker.setGpu("NONE");
        worker.setVramGb(0);
        worker.setSupportedModels(List.of("llama3.2"));
        worker.setStatus(WorkerStatus.ONLINE);
        return worker;
    }
}
