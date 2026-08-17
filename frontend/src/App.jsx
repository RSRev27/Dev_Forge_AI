import { useEffect, useState } from "react";
import {
  ApiError,
  authApi,
  conversationApi,
  taskApi,
  userApi,
  workerNodeApi,
} from "./api/api";
import {
  canManageUsers,
  canManageWorkers,
  canSubmitPrompts,
  clearSession,
  getStoredUser,
  storeSession,
} from "./auth/authStorage";
import LoginPage from "./components/LoginPage";
import ConversationSidebar from "./components/ConversationSidebar";
import ChatThread from "./components/ChatThread";
import WorkerFleetPanel from "./components/WorkerFleetPanel";
import UsersPanel from "./components/UsersPanel";
import "./App.css";

const CURRENT_CONVERSATION_KEY = "devforge.currentConversationId";

function App() {
  const [user, setUser] = useState(() => getStoredUser());
  const [workers, setWorkers] = useState([]);
  const [tasks, setTasks] = useState([]);
  const [conversations, setConversations] = useState([]);
  const [users, setUsers] = useState([]);
  const [activeConversationId, setActiveConversationId] = useState(() =>
    localStorage.getItem(CURRENT_CONVERSATION_KEY) || null
  );
  const [activeConversationTasks, setActiveConversationTasks] = useState([]);
  const [tab, setTab] = useState("chat");
  const [message, setMessage] = useState("");
  const [isLoading, setIsLoading] = useState(false);

  function signOut(notice) {
    clearSession();
    localStorage.removeItem(CURRENT_CONVERSATION_KEY);
    setUser(null);
    setWorkers([]);
    setTasks([]);
    setConversations([]);
    setUsers([]);
    setActiveConversationId(null);
    setActiveConversationTasks([]);
    setTab("chat");
    setMessage(notice || "");
  }

  async function loadDashboard() {
    if (!user) {
      return;
    }

    try {
      const [workerData, taskData, conversationData] = await Promise.all([
        workerNodeApi.getAll(),
        taskApi.getAll(),
        conversationApi.getAll(),
      ]);

      setWorkers(workerData);
      setTasks(taskData);
      setConversations(conversationData);

      if (canManageUsers(user)) {
        setUsers(await userApi.getAll());
      }
    } catch (error) {
      if (error instanceof ApiError && error.status === 401) {
        signOut("Your session expired. Please sign in again.");
        return;
      }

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

  useEffect(() => {
    // Both the first load and the poll run from timer callbacks rather than synchronously in
    // the effect body, so every state update originates from the timer (the external system)
    // instead of cascading renders during the effect itself.
    const initialLoad = setTimeout(loadDashboard, 0);
    const interval = setInterval(loadDashboard, 5000);

    return () => {
      clearTimeout(initialLoad);
      clearInterval(interval);
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [user, activeConversationId]);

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

  async function handleLogin(username, password) {
    const session = await authApi.login(username, password);
    const signedInUser = { username: session.username, role: session.role };

    storeSession(session.token, signedInUser);
    setUser(signedInUser);
    setMessage("");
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

  async function createUser(newUser) {
    try {
      await userApi.create(newUser);
      setMessage("User created.");
      await loadDashboard();
    } catch (error) {
      setMessage("Failed to create user. Check the username and password length.");
      console.error(error);
    }
  }

  async function updateUserRole(username, role) {
    try {
      await userApi.updateRole(username, role);
      setMessage("User role updated.");
      await loadDashboard();
    } catch (error) {
      setMessage("Failed to update user role.");
      console.error(error);
    }
  }

  async function deleteUser(username) {
    try {
      await userApi.delete(username);
      setMessage("User removed.");
      await loadDashboard();
    } catch (error) {
      setMessage("Failed to remove user.");
      console.error(error);
    }
  }

  if (!user) {
    return (
      <>
        {message && <div className="message login-message">{message}</div>}
        <LoginPage onLogin={handleLogin} />
      </>
    );
  }

  const maySubmitPrompts = canSubmitPrompts(user);
  const mayManageWorkers = canManageWorkers(user);
  const mayManageUsers = canManageUsers(user);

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

        <div className="header-side">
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

          <div className="session-bar">
            <span className="session-user">
              {user.username} · <span className="badge">{user.role}</span>
            </span>
            <button type="button" className="secondary-button" onClick={() => signOut("")}>
              Sign Out
            </button>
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
        {mayManageUsers && (
          <button
            type="button"
            className={tab === "users" ? "tab active" : "tab"}
            onClick={() => setTab("users")}
          >
            Users
          </button>
        )}
      </nav>

      {tab === "chat" && (
        <main className="chat-layout">
          <ConversationSidebar
            conversations={conversations}
            activeConversationId={activeConversationId}
            canManage={maySubmitPrompts}
            onSelectConversation={selectConversation}
            onNewConversation={startNewConversation}
            onRenameConversation={renameConversation}
            onDeleteConversation={deleteConversation}
          />

          <ChatThread
            tasks={activeConversationTasks}
            workerById={workerById}
            isLoading={isLoading}
            canSubmit={maySubmitPrompts}
            onSubmitPrompt={submitPrompt}
            onBlankPrompt={reportBlankPrompt}
          />
        </main>
      )}

      {tab === "fleet" && (
        <main className="fleet-layout">
          <WorkerFleetPanel
            workers={workers}
            canManage={mayManageWorkers}
            onRegisterWorker={registerWorker}
            onHeartbeat={sendHeartbeat}
            onDeleteWorker={deleteWorker}
            onRefresh={loadDashboard}
          />
        </main>
      )}

      {tab === "users" && mayManageUsers && (
        <main className="fleet-layout">
          <UsersPanel
            users={users}
            currentUsername={user.username}
            onCreateUser={createUser}
            onUpdateRole={updateUserRole}
            onDeleteUser={deleteUser}
          />
        </main>
      )}
    </div>
  );
}

export default App;
