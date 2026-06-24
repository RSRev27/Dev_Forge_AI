const BASE_URL = "http://localhost:8000";

async function request(path, options = {}) {
  const response = await fetch(`${BASE_URL}${path}`, {
    headers: {
      "Content-Type": "application/json",
    },
    ...options,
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