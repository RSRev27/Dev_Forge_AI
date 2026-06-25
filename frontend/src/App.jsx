import { useEffect, useState } from "react";
import { nodeApi, taskApi } from "./api/api";
import "./App.css";
import { workerApi } from "./api/workerApi";

function App() {
  const [nodes, setNodes] = useState([]);
  const [tasks, setTasks] = useState([]);
  const [message, setMessage] = useState("");
  const [taskResults, setTaskResults] = useState({});
  const [workerStatus, setWorkerStatus] = useState(null);
  const [workerHistory, setWorkerHistory] = useState([]);

  const [nodeForm, setNodeForm] = useState({
    name: "",
    host: "localhost",
    port: 8000,
    cpuCores: 4,
    ramGb: 16,
    gpu: "GTX 1660 Ti",
    vramGb: 6,
  });

  const [taskForm, setTaskForm] = useState({
    prompt: "",
    taskType: "CHAT",
  });

  useEffect(() => {
    loadDashboard();

    const interval = setInterval(() => {
      loadDashboard();
      loadWorkerHistory();
    }, 5000);

    return () => clearInterval(interval);
  }, []);

  const onlineNodeCount = nodes.filter((node) => node.status === "ONLINE").length;
  const runningTaskCount = tasks.filter((task) => task.status === "RUNNING").length;
  const completedTaskCount = tasks.filter((task) => task.status === "COMPLETED").length;

  async function loadDashboard() {
    try {
      const [nodeData, taskData] = await Promise.all([
        nodeApi.getAll(),
        taskApi.getAll(),
      ]);

      setNodes(nodeData);
      setTasks(taskData);
      setMessage("");
    } catch (error) {
      setMessage("Failed to load dashboard. Check if backend is running.");
      console.error(error);
    }
  }

  async function registerNode(event) {
    event.preventDefault();

    try {
      await nodeApi.register({
        ...nodeForm,
        port: Number(nodeForm.port),
        cpuCores: Number(nodeForm.cpuCores),
        ramGb: Number(nodeForm.ramGb),
        vramGb: Number(nodeForm.vramGb),
      });

      setMessage("Node registered successfully.");
      setNodeForm({
        name: "",
        host: "localhost",
        port: 8000,
        cpuCores: 4,
        ramGb: 16,
        gpu: "GTX 1660 Ti",
        vramGb: 6,
      });

      loadDashboard();
    } catch (error) {
      setMessage("Failed to register node.");
      console.error(error);
    }
  }

  async function createTask(event) {
    event.preventDefault();

    try {
      await taskApi.create(taskForm);

      setMessage("Task created successfully.");
      setTaskForm({
        prompt: "",
        taskType: "CHAT",
      });

      loadDashboard();
    } catch (error) {
      setMessage("Failed to create task.");
      console.error(error);
    }
  }

  async function sendHeartbeat(id) {
    try {
      await nodeApi.heartbeat(id);
      setMessage("Heartbeat sent.");
      loadDashboard();
    } catch (error) {
      setMessage("Failed to send heartbeat.");
      console.error(error);
    }
  }

  async function deleteNode(id) {
    try {
      await nodeApi.delete(id);
      setMessage("Node deleted.");
      loadDashboard();
    } catch (error) {
      setMessage("Failed to delete node.");
      console.error(error);
    }
  }

  async function completeTask(id) {
    try {
      const result = taskResults[id] || "Task completed from dashboard.";

      await taskApi.complete(id, result);

      setMessage("Task marked as complete.");
      setTaskResults({
        ...taskResults,
        [id]: "",
      });

      loadDashboard();
    } catch (error) {
      setMessage("Failed to complete task.");
      console.error(error);
    }
  }

  function findBestAvailableNode() {
    const onlineNodes = nodes.filter((node) => node.status === "ONLINE");

    if (onlineNodes.length === 0) {
      return null;
    }

    return onlineNodes.reduce((bestNode, currentNode) => {
      const bestNodeRunningTasks = tasks.filter(
        (task) => task.status === "RUNNING" && task.assignedNodeId === bestNode.id
      ).length;

      const currentNodeRunningTasks = tasks.filter(
        (task) => task.status === "RUNNING" && task.assignedNodeId === currentNode.id
      ).length;

      return currentNodeRunningTasks < bestNodeRunningTasks ? currentNode : bestNode;
    });
  }

  function getNodeNameById(nodeId) {
    if (!nodeId) {
      return "Not assigned";
    }

    const node = nodes.find((node) => node.id === nodeId);
    return node ? node.name : "Unknown node";
  }

  function getTaskName(task) {
    if (!task) {
      return "Unknown task";
    }

    const promptPreview = task.prompt?.trim();

    if (!promptPreview) {
      return `${task.taskType || "AI"} task`;
    }

    return promptPreview.length > 54
      ? `${promptPreview.slice(0, 54)}...`
      : promptPreview;
  }

  function getTaskNameById(taskId) {
    const task = tasks.find((task) => task.id === taskId);
    return getTaskName(task);
  }

  function getNodeNameForTask(task) {
    return getNodeNameById(task.assignedNodeId || task.preferredNodeId);
  }

  function formatDateTime(value) {
    if (!value) {
      return "Not available";
    }

    return new Date(value).toLocaleString();
  }

  function replaceKnownIds(text) {
    if (!text) {
      return "Not available";
    }

    let readableText = text;

    nodes.forEach((node) => {
      readableText = readableText.replaceAll(node.id, node.name);
    });

    tasks.forEach((task) => {
      readableText = readableText.replaceAll(task.id, getTaskName(task));
    });

    return readableText;
  }

  function getWorkerStatusRows() {
    if (!workerStatus) {
      return [];
    }

    return [
      ["Worker", workerStatus.running ? "Running" : "Stopped"],
      ["Node", getNodeNameById(workerStatus.nodeId)],
      ["Poll interval", `${workerStatus.pollIntervalSeconds} seconds`],
      ["Last status", workerStatus.lastStatus || "Not available"],
      ["Last task", workerStatus.lastTaskId ? getTaskNameById(workerStatus.lastTaskId) : "Not available"],
      ["Last message", replaceKnownIds(workerStatus.lastMessage)],
    ];
  }

  async function startTask(taskId) {
    try {
      const selectedNode = findBestAvailableNode();

      if (!selectedNode) {
        setMessage("No ONLINE node available. Register a node or send heartbeat first.");
        return;
      }

      await taskApi.start(taskId, selectedNode.id);

      setMessage(`Task started and assigned to ${selectedNode.name}.`);
      loadDashboard();
    } catch (error) {
      setMessage("Failed to start task.");
      console.error(error);
    }
  }

  async function failTask(id) {
    try {
      const reason = "Task failed from dashboard.";

      await taskApi.fail(id, reason);

      setMessage("Task marked as failed.");
      loadDashboard();
    } catch (error) {
      setMessage("Failed to fail task.");
      console.error(error);
    }
  }

  async function startAutoWorker(nodeId) {
    try {
      await workerApi.startAuto(nodeId);

      setMessage("Auto worker started.");

      loadWorkerStatus(nodeId);
    } catch (error) {
      setMessage("Failed to start auto worker.");
      console.error(error);
    }
  }

  async function stopAutoWorker(nodeId) {
    try {
      await workerApi.stopAuto(nodeId);

      setMessage("Auto worker stopped.");

      loadWorkerStatus(nodeId);
    } catch (error) {
      setMessage("Failed to stop auto worker.");
      console.error(error);
    }
  }

  async function loadWorkerStatus(nodeId) {
    try {
      const data = await workerApi.getStatus(nodeId);

      setWorkerStatus(data);
    } catch (error) {
      console.error(error);
    }
  }

  async function loadWorkerHistory() {
    try {
      const data = await workerApi.getHistory();

      setWorkerHistory(data);
    } catch (error) {
      console.error(error);
    }
  }

  return (
    <div className="app">
      <header className="header">
        <div>
          <p className="eyebrow">Distributed AI control plane</p>
          <h1>Dev Forge AI</h1>
          <p>Monitor machines, dispatch prompts, and review worker output from one focused dashboard.</p>
        </div>

        <div className="header-stats" aria-label="Dashboard summary">
          <div>
            <strong>{onlineNodeCount}</strong>
            <span>online nodes</span>
          </div>
          <div>
            <strong>{runningTaskCount}</strong>
            <span>running tasks</span>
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
              <p className="eyebrow">Capacity</p>
              <h2>Register Machine Node</h2>
            </div>
          </div>

          <form onSubmit={registerNode} className="form">
            <input
              placeholder="Node name"
              value={nodeForm.name}
              onChange={(e) =>
                setNodeForm({ ...nodeForm, name: e.target.value })
              }
            />

            <input
              placeholder="Host"
              value={nodeForm.host}
              onChange={(e) =>
                setNodeForm({ ...nodeForm, host: e.target.value })
              }
            />

            <input
              type="number"
              placeholder="Port"
              value={nodeForm.port}
              onChange={(e) =>
                setNodeForm({ ...nodeForm, port: e.target.value })
              }
            />

            <input
              type="number"
              placeholder="CPU cores"
              value={nodeForm.cpuCores}
              onChange={(e) =>
                setNodeForm({ ...nodeForm, cpuCores: e.target.value })
              }
            />

            <input
              type="number"
              placeholder="RAM GB"
              value={nodeForm.ramGb}
              onChange={(e) =>
                setNodeForm({ ...nodeForm, ramGb: e.target.value })
              }
            />

            <input
              placeholder="GPU"
              value={nodeForm.gpu}
              onChange={(e) =>
                setNodeForm({ ...nodeForm, gpu: e.target.value })
              }
            />

            <input
              type="number"
              placeholder="VRAM GB"
              value={nodeForm.vramGb}
              onChange={(e) =>
                setNodeForm({ ...nodeForm, vramGb: e.target.value })
              }
            />

            <button type="submit">Register Node</button>
          </form>
        </section>

        <section className="card">
          <div className="section-heading">
            <div>
              <p className="eyebrow">Queue</p>
              <h2>Create AI Task</h2>
            </div>
          </div>

          <form onSubmit={createTask} className="form">
            <textarea
              placeholder="Enter AI prompt"
              value={taskForm.prompt}
              onChange={(e) =>
                setTaskForm({ ...taskForm, prompt: e.target.value })
              }
            />

            <select
              value={taskForm.taskType}
              onChange={(e) =>
                setTaskForm({ ...taskForm, taskType: e.target.value })
              }
            >
              <option value="CHAT">CHAT</option>
              <option value="CODE">CODE</option>
              <option value="SUMMARY">SUMMARY</option>
            </select>

            <button type="submit">Create Task</button>
          </form>
        </section>

        <section className="card wide">
          <div className="section-heading">
            <div>
              <p className="eyebrow">Fleet</p>
              <h2>Machine Nodes</h2>
            </div>
            <button className="secondary-button" onClick={loadDashboard}>
              Refresh
            </button>
          </div>

          <div className="list">
            {nodes.length === 0 && <p className="empty-state">No nodes registered.</p>}

            {nodes.map((node) => (
              <div key={node.id} className="list-item">
                <div>
                  <div className="item-title">
                    <h3>{node.name}</h3>
                    <span className={`badge ${node.status.toLowerCase()}`}>{node.status}</span>
                  </div>
                  <p className="muted">
                    {node.host}:{node.port}
                  </p>
                  <p className="metadata">
                    CPU: {node.cpuCores} cores | RAM: {node.ramGb} GB | GPU:{" "}
                    {node.gpu || "N/A"} | VRAM: {node.vramGb} GB
                  </p>
                </div>

                <div className="actions">
                  <button onClick={() => sendHeartbeat(node.id)}>
                    Heartbeat
                  </button>
                  <button className="danger-button" onClick={() => deleteNode(node.id)}>
                    Delete
                  </button>
                </div>
              </div>
            ))}
          </div>
        </section>

        <section className="card">
          <div className="section-heading">
            <div>
              <p className="eyebrow">Automation</p>
              <h2>Worker Controls</h2>
            </div>
          </div>

          <div className="list compact-list">
            {nodes.length === 0 && <p className="empty-state">Register a node to enable worker controls.</p>}

            {nodes.map((node) => (
              <div key={node.id} className="list-item compact">
                <div>
                  <h3>{node.name}</h3>
                  <span className={`badge ${node.status.toLowerCase()}`}>{node.status}</span>
                </div>

                <div className="actions stacked">
                  <button onClick={() => startAutoWorker(node.id)}>Start Auto Worker</button>

                  <button className="danger-button" onClick={() => stopAutoWorker(node.id)}>
                    Stop Auto Worker
                  </button>

                  <button className="secondary-button" onClick={() => loadWorkerStatus(node.id)}>
                    Refresh Status
                  </button>
                </div>
              </div>
            ))}
          </div>
        </section>

        <section className="card">
          <div className="section-heading">
            <div>
              <p className="eyebrow">Runtime</p>
              <h2>Worker Status</h2>
            </div>
          </div>

          {workerStatus ? (
            <div className="status-panel">
              {getWorkerStatusRows().map(([label, value]) => (
                <div key={label} className="status-row">
                  <span>{label}</span>
                  <strong>{value}</strong>
                </div>
              ))}
            </div>
          ) : (
            <p className="empty-state">No status loaded</p>
          )}
        </section>

        <section className="card">
          <div className="section-heading">
            <div>
              <p className="eyebrow">Recent runs</p>
              <h2>Worker Execution History</h2>
            </div>
          </div>

          <div className="list compact-list">
            {workerHistory.length === 0 && <p className="empty-state">No worker executions yet.</p>}

            {workerHistory.map((record) => (
              <div key={`${record.taskId}-${record.completedAt}`} className="list-item compact">
                <div>
                  <div className="item-title">
                    <h3>{record.prompt ? getTaskName(record) : getTaskNameById(record.taskId)}</h3>
                    <span className={`badge ${record.status.toLowerCase()}`}>{record.status}</span>
                  </div>
                  <p className="metadata">Type: {record.taskType || "AI"}</p>
                  <p className="metadata">Node: {getNodeNameById(record.nodeId)}</p>
                  <p className="metadata">Duration: {record.durationMs} ms</p>
                  <p className="muted">Completed: {formatDateTime(record.completedAt)}</p>
                  {record.resultPreview && (
                    <div className="result-panel compact-result">
                      <span>AI response preview</span>
                      <p>{record.resultPreview}</p>
                    </div>
                  )}
                  {record.errorMessage && (
                    <div className="result-panel error-result">
                      <span>Error</span>
                      <p>{replaceKnownIds(record.errorMessage)}</p>
                    </div>
                  )}
                </div>
              </div>
            ))}
          </div>
        </section>

        <section className="card wide">
          <div className="section-heading">
            <div>
              <p className="eyebrow">Work queue</p>
              <h2>Tasks</h2>
            </div>
          </div>

          <div className="list">
            {tasks.length === 0 && <p className="empty-state">No tasks created.</p>}

            {tasks.map((task) => (
              <div key={task.id} className="list-item">
                <div>
                  <div className="item-title">
                    <h3>{getTaskName(task)}</h3>
                    <span className={`badge ${task.status.toLowerCase()}`}>{task.status}</span>
                  </div>
                  <p className="metadata">Type: {task.taskType}</p>
                  <p>{task.prompt}</p>
                  <p className="metadata">Assigned Node: {getNodeNameForTask(task)}</p>
                  {task.result && (
                    <div className="result-panel">
                      <span>AI response</span>
                      <p>{task.result}</p>
                    </div>
                  )}
                  {task.errorMessage && (
                    <div className="result-panel error-result">
                      <span>Error</span>
                      <p>{replaceKnownIds(task.errorMessage)}</p>
                    </div>
                  )}
                </div>

                <div className="task-complete-box">
                  <textarea
                    placeholder="Enter task result before completing"
                    value={taskResults[task.id] || ""}
                    onChange={(e) =>
                      setTaskResults({
                        ...taskResults,
                        [task.id]: e.target.value,
                      })
                    }
                  />

                  <div className="actions">
                    <button
                      onClick={() => startTask(task.id)}
                      disabled={
                        task.status === "RUNNING" ||
                        task.status === "COMPLETED" ||
                        task.status === "FAILED"
                      }
                    >
                      Run AI Worker
                    </button>

                    <button
                      onClick={() => completeTask(task.id)}
                      disabled={task.status === "COMPLETED" || task.status === "FAILED"}
                    >
                      Complete
                    </button>

                    <button
                      className="danger-button"
                      onClick={() => failTask(task.id)}
                      disabled={task.status === "COMPLETED" || task.status === "FAILED"}
                    >
                      Fail
                    </button>
                  </div>
                </div>
              </div>
            ))}
          </div>
        </section>
      </main>
    </div>
  );
}

export default App;
