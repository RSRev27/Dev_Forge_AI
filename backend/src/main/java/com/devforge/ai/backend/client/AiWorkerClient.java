package com.devforge.ai.backend.client;

import com.devforge.ai.backend.model.AiTask;
import com.devforge.ai.backend.model.MachineNode;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
public class AiWorkerClient {

    private final RestClient restClient = RestClient.create();

    public AiWorkerResponse processTask(MachineNode node, AiTask task) {
        String url = "http://" + node.getHost() + ":" + node.getPort() + "/api/ai/process";

        AiWorkerRequest request = new AiWorkerRequest(
                task.getId(),
                task.getPrompt(),
                task.getTaskType()
        );

        return restClient.post()
                .uri(url)
                .body(request)
                .retrieve()
                .body(AiWorkerResponse.class);
    }

    public record AiWorkerRequest(
            String taskId,
            String prompt,
            String taskType
    ) {
    }

    public record AiWorkerResponse(
            String result
    ) {
    }
}