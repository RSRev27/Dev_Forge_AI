import { getToken } from "../auth/authStorage";

const API_BASE_URL =
  import.meta.env.VITE_API_BASE_URL || "http://localhost:8080";

export class ApiError extends Error {
  constructor(message, status) {
    super(message);
    this.name = "ApiError";
    this.status = status;
  }
}

function authHeaders() {
  const token = getToken();

  return token ? { Authorization: `Bearer ${token}` } : {};
}

async function request(path, options = {}) {
  const { headers, ...requestOptions } = options;

  const response = await fetch(`${API_BASE_URL}${path}`, {
    ...requestOptions,
    headers: {
      "Content-Type": "application/json",
      ...authHeaders(),
      ...(headers || {}),
    },
  });

  if (!response.ok) {
    const errorText = await response.text();
    throw new ApiError(errorText || "API request failed", response.status);
  }

  if (response.status === 204) {
    return null;
  }

  return response.json();
}

export const authApi = {
  login: (username, password) =>
    request("/api/auth/login", {
      method: "POST",
      body: JSON.stringify({ username, password }),
    }),

  me: () => request("/api/auth/me"),
};

export const userApi = {
  getAll: () => request("/api/users"),

  create: (user) =>
    request("/api/users", {
      method: "POST",
      body: JSON.stringify(user),
    }),

  updateRole: (username, role) =>
    request(`/api/users/${username}/role`, {
      method: "PATCH",
      body: JSON.stringify({ role }),
    }),

  delete: (username) =>
    request(`/api/users/${username}`, {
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
};
