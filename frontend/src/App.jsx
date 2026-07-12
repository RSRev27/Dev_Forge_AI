import { useEffect, useState } from "react";
import { conversationApi, taskApi, workerNodeApi } from "./api/api";
import ConversationSidebar from "./components/ConversationSidebar";
import ChatThread from "./components/ChatThread";
import WorkerFleetPanel from "./components/WorkerFleetPanel";
import "./App.css";

const CURRENT_CONVERSATION_KEY = "devforge.currentConversationId";

function App() {
  const [workers, setWorkers] = useState([]);
  const [tasks, setTasks] = useState([]);
  const [conversations, setConversations] = useState([]);
  const [activeConversationId, setActiveConversationId] = useState(() =>
    localStorage.getItem(CURRENT_CONVERSATION_KEY) || null
  );
  const [activeConversationTasks, setActiveConversationTasks] = useState([]);
  const [tab, setTab] = useState("chat");
  const [message, setMessage] = useState("");
  const [isLoading, setIsLoading] = useState(false);

  useEffect(() => {
    loadDashboard();

    const interval = setInterval(loadDashboard, 5000);

    return () => clearInterval(interval);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [activeConversationId]);

  const workerById = new Map(workers.map((worker) => [worker.id, worker]));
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
      const [workerData, taskData, conversationData] = await Promise.all([
        workerNodeApi.getAll(),
        taskApi.getAll(),
        conversationApi.getAll(),
      ]);

      setWorkers(workerData);
      setTasks(taskData);
      setConversations(conversationData);
    } catch (error) {
      setMessage("Unable to refresh dashboard. Check that the backend is running.");
      console.error(error);
      return;
    }

    if (!activeConversationId) {
      setActiveConversationTasks([]);
      return;
    }

    try {
      const detail = await conversationApi.getById(activeConversationId);
      setActiveConversationTasks(detail.tasks || []);
    } catch (error) {
      setActiveConversationTasks([]);
      setActiveConversationId(null);
      localStorage.removeItem(CURRENT_CONVERSATION_KEY);
      console.error(error);
    }
  }

  function selectConversation(conversationId) {
    setActiveConversationId(conversationId);
    localStorage.setItem(CURRENT_CONVERSATION_KEY, conversationId);
  }

  function startNewConversation() {
    setActiveConversationId(null);
    setActiveConversationTasks([]);
    localStorage.removeItem(CURRENT_CONVERSATION_KEY);
  }

  async function renameConversation(conversationId, title) {
    try {
      await conversationApi.rename(conversationId, title);
      setMessage("Conversation renamed.");
      await loadDashboard();
    } catch (error) {
      setMessage("Failed to rename conversation.");
      console.error(error);
    }
  }

  async function deleteConversation(conversationId) {
    try {
      await conversationApi.delete(conversationId);

      if (conversationId === activeConversationId) {
        startNewConversation();
      }

      setMessage("Conversation deleted.");
      await loadDashboard();
    } catch (error) {
      setMessage("Failed to delete conversation.");
      console.error(error);
    }
  }

  async function submitPrompt(payload) {
    setIsLoading(true);

    try {
      const shouldContinue = Boolean(activeConversationId);

      const createdTask = await taskApi.create({
        ...payload,
        conversationMode: shouldContinue ? "SAME_CHAT" : "NEW_CHAT",
        conversationId: shouldContinue ? activeConversationId : "",
      });

      if (createdTask.conversationId) {
        selectConversation(createdTask.conversationId);
      }

      setMessage("Task queued for an available worker.");
      await loadDashboard();
    } catch (error) {
      setMessage("Task creation failed.");
      console.error(error);
    } finally {
      setIsLoading(false);
    }
  }

  function reportBlankPrompt() {
    setMessage("Enter a prompt before creating a task.");
  }

  async function registerWorker(worker) {
    try {
      await workerNodeApi.register(worker);
      setMessage("Worker registered.");
      await loadDashboard();
    } catch (error) {
      setMessage("Worker registration failed. Check the form values.");
      console.error(error);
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

      <nav className="tab-bar" aria-label="Main navigation">
        <button
          type="button"
          className={tab === "chat" ? "tab active" : "tab"}
          onClick={() => setTab("chat")}
        >
          Chat
        </button>
        <button
          type="button"
          className={tab === "fleet" ? "tab active" : "tab"}
          onClick={() => setTab("fleet")}
        >
          Worker Fleet
        </button>
      </nav>

      {tab === "chat" ? (
        <main className="chat-layout">
          <ConversationSidebar
            conversations={conversations}
            activeConversationId={activeConversationId}
            onSelectConversation={selectConversation}
            onNewConversation={startNewConversation}
            onRenameConversation={renameConversation}
            onDeleteConversation={deleteConversation}
          />

          <ChatThread
            tasks={activeConversationTasks}
            workerById={workerById}
            isLoading={isLoading}
            onSubmitPrompt={submitPrompt}
            onBlankPrompt={reportBlankPrompt}
          />
        </main>
      ) : (
        <main className="fleet-layout">
          <WorkerFleetPanel
            workers={workers}
            onRegisterWorker={registerWorker}
            onHeartbeat={sendHeartbeat}
            onDeleteWorker={deleteWorker}
            onRefresh={loadDashboard}
          />
        </main>
      )}
    </div>
  );
}

export default App;
