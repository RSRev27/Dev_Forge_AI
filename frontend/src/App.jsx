import { useEffect, useMemo, useState } from "react";
import { taskApi, workerNodeApi } from "./api/api";
import "./App.css";

const CURRENT_CONVERSATION_KEY = "devforge.currentConversationId";

const defaultTaskForm = {
  prompt: "",
  taskType: "CHAT",
  requestedModel: "llama3.2",
  conversationMode: "CONTINUE",
};

const defaultWorkerForm = {
  name: "local-ai-worker",
  host: "localhost",
  port: 8001,
  cpuCores: 4,
  ramGb: 16,
  gpu: "GTX 1660 Ti",
  vramGb: 6,
  supportedModels: "llama3.2,tinyllama",
  maxConcurrentTasks: 1,
};

function App() {
  const [workers, setWorkers] = useState([]);
  const [tasks, setTasks] = useState([]);
  const [message, setMessage] = useState("");
  const [isLoading, setIsLoading] = useState(false);
  const [taskForm, setTaskForm] = useState(defaultTaskForm);
  const [workerForm, setWorkerForm] = useState(defaultWorkerForm);
  const [currentConversationId, setCurrentConversationId] = useState(() =>
    localStorage.getItem(CURRENT_CONVERSATION_KEY) || ""
  );

  useEffect(() => {
    loadDashboard();

    const interval = setInterval(loadDashboard, 5000);

    return () => clearInterval(interval);
  }, []);

  const workerById = useMemo(() => {
    return new Map(workers.map((worker) => [worker.id, worker]));
  }, [workers]);

  const sortedTasks = useMemo(() => {
    return [...tasks].sort((taskA, taskB) => {
      const createdA = Date.parse(taskA.createdAt || "") || 0;
      const createdB = Date.parse(taskB.createdAt || "") || 0;

      return createdB - createdA;
    });
  }, [tasks]);

  const onlineWorkerCount = workers.filter(
    (worker) => worker.status === "ONLINE"
  ).length;
  const activeTaskCount = tasks.filter((task) =>
    ["ASSIGNED", "RUNNING"].includes(task.status)
  ).length;
  const completedTaskCount = tasks.filter(
    (task) => task.status === "COMPLETED"
  ).length;

  async function loadDashboard() {
    try {
      const [workerData, taskData] = await Promise.all([
        workerNodeApi.getAll(),
        taskApi.getAll(),
      ]);

      setWorkers(workerData);
      setTasks(taskData);
    } catch (error) {
      setMessage("Unable to refresh dashboard. Check that the backend is running.");
      console.error(error);
    }
  }

  async function registerWorker(event) {
    event.preventDefault();

    try {
      await workerNodeApi.register({
        name: workerForm.name.trim(),
        host: workerForm.host.trim(),
        port: Number(workerForm.port),
        cpuCores: Number(workerForm.cpuCores),
        ramGb: Number(workerForm.ramGb),
        gpu: workerForm.gpu.trim(),
        vramGb: Number(workerForm.vramGb),
        supportedModels: parseSupportedModels(workerForm.supportedModels),
        maxConcurrentTasks: Number(workerForm.maxConcurrentTasks),
      });

      setMessage("Worker registered.");
      await loadDashboard();
    } catch (error) {
      setMessage("Worker registration failed. Check the form values.");
      console.error(error);
    }
  }

  async function createTask(event) {
    event.preventDefault();

    if (!taskForm.prompt.trim()) {
      setMessage("Enter a prompt before creating a task.");
      return;
    }

    setIsLoading(true);

    try {
      const shouldContinue =
        taskForm.conversationMode === "CONTINUE" && currentConversationId;

      const createdTask = await taskApi.create({
        prompt: taskForm.prompt.trim(),
        taskType: taskForm.taskType,
        requestedModel: taskForm.requestedModel.trim(),
        conversationMode: shouldContinue ? "SAME_CHAT" : "NEW_CHAT",
        conversationId: shouldContinue ? currentConversationId : "",
      });

      if (createdTask.conversationId) {
        setCurrentConversationId(createdTask.conversationId);
        localStorage.setItem(CURRENT_CONVERSATION_KEY, createdTask.conversationId);
      }

      setTaskForm({
        ...taskForm,
        prompt: "",
        conversationMode: "CONTINUE",
      });
      setMessage("Task queued for an available worker.");
      await loadDashboard();
    } catch (error) {
      setMessage("Task creation failed.");
      console.error(error);
    } finally {
      setIsLoading(false);
    }
  }

  async function sendHeartbeat(workerId) {
    try {
      await workerNodeApi.heartbeat(workerId);
      setMessage("Heartbeat sent.");
      await loadDashboard();
    } catch (error) {
      setMessage("Heartbeat failed.");
      console.error(error);
    }
  }

  async function deleteWorker(workerId) {
    try {
      await workerNodeApi.delete(workerId);
      setMessage("Worker removed.");
      await loadDashboard();
    } catch (error) {
      setMessage("Failed to remove worker.");
      console.error(error);
    }
  }

  function parseSupportedModels(value) {
    return value
      .split(",")
      .map((model) => model.trim())
      .filter(Boolean);
  }

  function getAssignedWorkerName(task) {
    const workerId = task.assignedWorkerId || task.assignedNodeId;

    if (!workerId) {
      return "Unassigned";
    }

    return workerById.get(workerId)?.name || "Assigned worker unavailable";
  }

  function formatDateTime(value) {
    if (!value) {
      return "Not available";
    }

    const date = new Date(value);

    if (Number.isNaN(date.getTime())) {
      return "Not available";
    }

    return date.toLocaleString();
  }

  function getTaskTitle(task) {
    const prompt = task.prompt?.trim();

    if (!prompt) {
      return `${task.taskType || "AI"} task`;
    }

    return prompt.length > 64 ? `${prompt.slice(0, 64)}...` : prompt;
  }

  function getWorkerModels(worker) {
    if (!worker.supportedModels || worker.supportedModels.length === 0) {
      return "No model list";
    }

    return worker.supportedModels.join(", ");
  }

  return (
    <div className="app">
      <header className="header">
        <div className="brand-block">
          <img
            className="brand-logo"
            src="/devforge-logo.svg"
            alt="DevForge AI logo"
          />
          <div>
            <p className="eyebrow">Distributed AI control plane</p>
            <h1>DevForge AI</h1>
            <p>
              Submit prompts, monitor worker capacity, and read model output without
              exposing internal routing IDs.
            </p>
          </div>
        </div>

        <div className="header-stats" aria-label="Dashboard summary">
          <div>
            <strong>{onlineWorkerCount}</strong>
            <span>online workers</span>
          </div>
          <div>
            <strong>{activeTaskCount}</strong>
            <span>active tasks</span>
          </div>
          <div>
            <strong>{completedTaskCount}</strong>
            <span>completed</span>
          </div>
        </div>
      </header>

      {message && <div className="message">{message}</div>}

      <main className="grid">
        <section className="card">
          <div className="section-heading">
            <div>
              <p className="eyebrow">Queue</p>
              <h2>Create AI Task</h2>
            </div>
          </div>

          <form onSubmit={createTask} className="form">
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
                  setTaskForm({
                    ...taskForm,
                    requestedModel: event.target.value,
                  })
                }
              />
            </div>

            <select
              value={taskForm.conversationMode}
              onChange={(event) =>
                setTaskForm({
                  ...taskForm,
                  conversationMode: event.target.value,
                })
              }
            >
              <option value="CONTINUE">Continue current conversation</option>
              <option value="NEW">Start new conversation</option>
            </select>

            <button type="submit" disabled={isLoading}>
              {isLoading ? "Queueing..." : "Submit Prompt"}
            </button>
          </form>
        </section>

        <section className="card">
          <div className="section-heading">
            <div>
              <p className="eyebrow">Capacity</p>
              <h2>Register Worker</h2>
            </div>
          </div>

          <form onSubmit={registerWorker} className="form">
            <div className="form-row">
              <input
                placeholder="Worker name"
                value={workerForm.name}
                onChange={(event) =>
                  setWorkerForm({ ...workerForm, name: event.target.value })
                }
              />

              <input
                placeholder="Host"
                value={workerForm.host}
                onChange={(event) =>
                  setWorkerForm({ ...workerForm, host: event.target.value })
                }
              />
            </div>

            <div className="form-row three">
              <input
                type="number"
                min="1"
                max="65535"
                placeholder="Port"
                value={workerForm.port}
                onChange={(event) =>
                  setWorkerForm({ ...workerForm, port: event.target.value })
                }
              />

              <input
                type="number"
                min="1"
                placeholder="CPU cores"
                value={workerForm.cpuCores}
                onChange={(event) =>
                  setWorkerForm({ ...workerForm, cpuCores: event.target.value })
                }
              />

              <input
                type="number"
                min="1"
                placeholder="RAM GB"
                value={workerForm.ramGb}
                onChange={(event) =>
                  setWorkerForm({ ...workerForm, ramGb: event.target.value })
                }
              />
            </div>

            <div className="form-row three">
              <input
                placeholder="GPU"
                value={workerForm.gpu}
                onChange={(event) =>
                  setWorkerForm({ ...workerForm, gpu: event.target.value })
                }
              />

              <input
                type="number"
                min="0"
                placeholder="VRAM GB"
                value={workerForm.vramGb}
                onChange={(event) =>
                  setWorkerForm({ ...workerForm, vramGb: event.target.value })
                }
              />

              <input
                type="number"
                min="1"
                placeholder="Max tasks"
                value={workerForm.maxConcurrentTasks}
                onChange={(event) =>
                  setWorkerForm({
                    ...workerForm,
                    maxConcurrentTasks: event.target.value,
                  })
                }
              />
            </div>

            <input
              placeholder="Supported models, comma-separated"
              value={workerForm.supportedModels}
              onChange={(event) =>
                setWorkerForm({
                  ...workerForm,
                  supportedModels: event.target.value,
                })
              }
            />

            <button type="submit">Register Worker</button>
          </form>
        </section>

        <section className="card wide">
          <div className="section-heading">
            <div>
              <p className="eyebrow">Fleet</p>
              <h2>Worker Dashboard</h2>
            </div>
            <button className="secondary-button" onClick={loadDashboard}>
              Refresh
            </button>
          </div>

          {workers.length === 0 ? (
            <p className="empty-state">No workers registered yet.</p>
          ) : (
            <div className="worker-grid">
              {workers.map((worker) => (
                <article key={worker.id} className="worker-card">
                  <div className="card-title-row">
                    <h3>{worker.name}</h3>
                    <span className={`badge ${worker.status?.toLowerCase()}`}>
                      {worker.status}
                    </span>
                  </div>

                  <div className="metric-grid">
                    <div>
                      <span>CPU</span>
                      <strong>{worker.cpuCores} cores</strong>
                    </div>
                    <div>
                      <span>RAM</span>
                      <strong>{worker.ramGb} GB</strong>
                    </div>
                    <div>
                      <span>GPU</span>
                      <strong>{worker.gpu || "None"}</strong>
                    </div>
                    <div>
                      <span>VRAM</span>
                      <strong>{worker.vramGb} GB</strong>
                    </div>
                  </div>

                  <div className="worker-detail">
                    <span>Supported models</span>
                    <strong>{getWorkerModels(worker)}</strong>
                  </div>

                  <div className="worker-detail">
                    <span>Load</span>
                    <strong>
                      {worker.currentLoad} / {worker.maxConcurrentTasks}
                    </strong>
                  </div>

                  <div className="worker-detail">
                    <span>Last heartbeat</span>
                    <strong>{formatDateTime(worker.lastHeartbeat)}</strong>
                  </div>

                  <div className="actions">
                    <button
                      type="button"
                      className="secondary-button"
                      onClick={() => sendHeartbeat(worker.id)}
                    >
                      Heartbeat
                    </button>
                    <button
                      type="button"
                      className="danger-button"
                      onClick={() => deleteWorker(worker.id)}
                    >
                      Remove
                    </button>
                  </div>
                </article>
              ))}
            </div>
          )}
        </section>

        <section className="card wide">
          <div className="section-heading">
            <div>
              <p className="eyebrow">Responses</p>
              <h2>Task Results</h2>
            </div>
            <button className="secondary-button" onClick={loadDashboard}>
              Refresh
            </button>
          </div>

          {sortedTasks.length === 0 ? (
            <p className="empty-state">No prompts have been submitted yet.</p>
          ) : (
            <div className="task-list">
              {sortedTasks.map((task) => (
                <article key={task.id} className="task-card">
                  <div className="card-title-row">
                    <h3>{getTaskTitle(task)}</h3>
                    <span className={`badge ${task.status?.toLowerCase()}`}>
                      {task.status}
                    </span>
                  </div>

                  <div className="task-meta">
                    <span>{task.taskType || "CHAT"}</span>
                    <span>Model: {task.requestedModel || "Backend default"}</span>
                    <span>Worker: {getAssignedWorkerName(task)}</span>
                    <span>Created: {formatDateTime(task.createdAt)}</span>
                    {task.completedAt && (
                      <span>Completed: {formatDateTime(task.completedAt)}</span>
                    )}
                  </div>

                  <div className="prompt-panel">
                    <span>Prompt</span>
                    <p>{task.prompt}</p>
                  </div>

                  <div className="response-panel">
                    <span>AI response</span>
                    {task.result ? (
                      <p>{task.result}</p>
                    ) : (
                      <p className="muted">
                        {task.errorMessage
                          ? "No response was returned."
                          : "Waiting for worker output..."}
                      </p>
                    )}
                  </div>

                  {task.errorMessage && (
                    <div className="error-panel">
                      <span>Error</span>
                      <p>{task.errorMessage}</p>
                    </div>
                  )}
                </article>
              ))}
            </div>
          )}
        </section>
      </main>
    </div>
  );
}

export default App;
