const API_BASE_URL =
  import.meta.env.VITE_API_BASE_URL || "http://localhost:8080";

function apiKeyHeaders() {
  const apiKey = import.meta.env.VITE_DEVFORGE_API_KEY || "";

  return apiKey.trim()
    ? { "X-DevForge-Api-Key": apiKey.trim() }
    : {};
}

async function request(path, options = {}) {
  const { headers, ...requestOptions } = options;

  const response = await fetch(`${API_BASE_URL}${path}`, {
    ...requestOptions,
    headers: {
      "Content-Type": "application/json",
      ...apiKeyHeaders(),
      ...(headers || {}),
    },
  });

  if (!response.ok) {
    const errorText = await response.text();
    throw new Error(errorText || "API request failed");
  }

  if (response.status === 204) {
    return null;
  }

  return response.json();
}

export const nodeApi = {
  getAll: () => request("/api/nodes"),

  register: (node) =>
    request("/api/nodes/register", {
      method: "POST",
      body: JSON.stringify(node),
    }),

  heartbeat: (id) =>
    request(`/api/nodes/${id}/heartbeat`, {
      method: "POST",
    }),

  delete: (id) =>
    request(`/api/nodes/${id}`, {
      method: "DELETE",
    }),
};

export const workerNodeApi = {
  getAll: () => request("/api/workers"),

  register: (worker) =>
    request("/api/workers/register", {
      method: "POST",
      body: JSON.stringify(worker),
    }),

  heartbeat: (id) =>
    request(`/api/workers/${id}/heartbeat`, {
      method: "POST",
    }),

  delete: (id) =>
    request(`/api/workers/${id}`, {
      method: "DELETE",
    }),
};

export const conversationApi = {
  getAll: () => request("/api/conversations"),

  getById: (id) => request(`/api/conversations/${id}`),

  rename: (id, title) =>
    request(`/api/conversations/${id}`, {
      method: "PATCH",
      body: JSON.stringify({ title }),
    }),

  delete: (id) =>
    request(`/api/conversations/${id}`, {
      method: "DELETE",
    }),
};

export const taskApi = {
  getAll: () => request("/api/tasks"),

  create: (task) =>
    request("/api/tasks", {
      method: "POST",
      body: JSON.stringify(task),
    }),

  start: (id, nodeId) =>
    request(`/api/tasks/${id}/start`, {
      method: "POST",
      body: JSON.stringify({
        nodeId: nodeId,
      }),
    }),

  complete: (id, result) =>
    request(`/api/tasks/${id}/complete`, {
      method: "POST",
      body: JSON.stringify({
        result: result,
      }),
    }),

  fail: (id, errorMessage) =>
    request(`/api/tasks/${id}/fail`, {
      method: "POST",
      body: JSON.stringify({
        errorMessage: errorMessage,
      }),
    }),
};
