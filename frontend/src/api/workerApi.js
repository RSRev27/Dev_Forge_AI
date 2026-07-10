const BASE_URL =
  import.meta.env.VITE_WORKER_API_BASE_URL || "http://localhost:8001";

function apiKeyHeaders() {
  const apiKey = import.meta.env.VITE_DEVFORGE_API_KEY || "";

  return apiKey.trim()
    ? { "X-DevForge-Api-Key": apiKey.trim() }
    : {};
}

async function request(path, options = {}) {
  const { headers, ...requestOptions } = options;

  const response = await fetch(`${BASE_URL}${path}`, {
    ...requestOptions,
    headers: {
      "Content-Type": "application/json",
      ...apiKeyHeaders(),
      ...(headers || {}),
    },
  });

  if (!response.ok) {
    const errorText = await response.text();
    throw new Error(errorText || `Request failed: ${response.status}`);
  }

  return response.json();
}

export const workerApi = {
  startAuto: (nodeId) =>
    request(`/worker/start-auto/${nodeId}`, {
      method: "POST",
    }),

  stopAuto: (nodeId) =>
    request(`/worker/stop-auto/${nodeId}`, {
      method: "POST",
    }),

  getStatus: (nodeId) => request(`/worker/status/${nodeId}`),

  getHistory: () => request("/worker/executions"),
};
