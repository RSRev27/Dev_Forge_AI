import { useState } from "react";
import { formatDateTime } from "../utils/format";

const defaultTaskForm = {
  prompt: "",
  taskType: "CHAT",
  requestedModel: "llama3.2",
};

function ChatThread({ tasks, workerById, isLoading, canSubmit, onSubmitPrompt, onBlankPrompt }) {
  const [taskForm, setTaskForm] = useState(defaultTaskForm);

  async function handleSubmit(event) {
    event.preventDefault();

    if (!taskForm.prompt.trim()) {
      onBlankPrompt();
      return;
    }

    await onSubmitPrompt({
      prompt: taskForm.prompt.trim(),
      taskType: taskForm.taskType,
      requestedModel: taskForm.requestedModel.trim(),
    });

    setTaskForm((current) => ({ ...current, prompt: "" }));
  }

  function getAssignedWorkerName(task) {
    const workerId = task.assignedWorkerId || task.assignedNodeId;

    if (!workerId) {
      return "Unassigned";
    }

    return workerById.get(workerId)?.name || "Assigned worker unavailable";
  }

  return (
    <section className="chat-thread">
      <div className="chat-messages">
        {tasks.length === 0 ? (
          <p className="empty-state">Start a new conversation by sending a prompt below.</p>
        ) : (
          tasks.map((task) => (
            <div key={task.id} className="chat-turn">
              <div className="chat-bubble user">
                <span className="chat-bubble-meta">{formatDateTime(task.createdAt)}</span>
                <p>{task.prompt}</p>
              </div>

              <div className="chat-bubble assistant">
                <div className="chat-bubble-meta">
                  <span className={`badge ${task.status?.toLowerCase()}`}>{task.status}</span>
                  <span>{getAssignedWorkerName(task)}</span>
                </div>
                {task.result ? (
                  <p>{task.result}</p>
                ) : task.errorMessage ? (
                  <p className="error-text">{task.errorMessage}</p>
                ) : (
                  <p className="muted">Waiting for worker output...</p>
                )}
              </div>
            </div>
          ))
        )}
      </div>

      {!canSubmit ? (
        <p className="composer-disabled">
          Your role is read-only. Ask an administrator for OPERATOR access to send prompts.
        </p>
      ) : (
      <form className="chat-composer" onSubmit={handleSubmit}>
        <textarea
          placeholder="Enter a prompt for the local model"
          value={taskForm.prompt}
          onChange={(event) =>
            setTaskForm({ ...taskForm, prompt: event.target.value })
          }
        />

        <div className="form-row">
          <select
            value={taskForm.taskType}
            onChange={(event) =>
              setTaskForm({ ...taskForm, taskType: event.target.value })
            }
          >
            <option value="CHAT">Chat</option>
            <option value="CODE">Code</option>
            <option value="SUMMARY">Summary</option>
          </select>

          <input
            placeholder="Requested model"
            value={taskForm.requestedModel}
            onChange={(event) =>
              setTaskForm({ ...taskForm, requestedModel: event.target.value })
            }
          />
        </div>

        <button type="submit" disabled={isLoading}>
          {isLoading ? "Queueing..." : "Submit Prompt"}
        </button>
      </form>
      )}
    </section>
  );
}

export default ChatThread;
