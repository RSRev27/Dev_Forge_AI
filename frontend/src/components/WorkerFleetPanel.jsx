import { useState } from "react";
import { formatDateTime } from "../utils/format";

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

function parseSupportedModels(value) {
  return value
    .split(",")
    .map((model) => model.trim())
    .filter(Boolean);
}

function getWorkerModels(worker) {
  if (!worker.supportedModels || worker.supportedModels.length === 0) {
    return "No model list";
  }

  return worker.supportedModels.join(", ");
}

function WorkerFleetPanel({
  workers,
  canManage,
  onRegisterWorker,
  onHeartbeat,
  onDeleteWorker,
  onRefresh,
}) {
  const [workerForm, setWorkerForm] = useState(defaultWorkerForm);

  async function handleRegister(event) {
    event.preventDefault();

    await onRegisterWorker({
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
  }

  return (
    <div className="fleet-panel">
      {canManage && (
      <section className="card">
        <div className="section-heading">
          <div>
            <p className="eyebrow">Capacity</p>
            <h2>Register Worker</h2>
          </div>
        </div>

        <form onSubmit={handleRegister} className="form">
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
      )}

      <section className="card wide">
        <div className="section-heading">
          <div>
            <p className="eyebrow">Fleet</p>
            <h2>Worker Dashboard</h2>
          </div>
          <button className="secondary-button" onClick={onRefresh}>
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

                {canManage && (
                  <div className="actions">
                    <button
                      type="button"
                      className="secondary-button"
                      onClick={() => onHeartbeat(worker.id)}
                    >
                      Heartbeat
                    </button>
                    <button
                      type="button"
                      className="danger-button"
                      onClick={() => onDeleteWorker(worker.id)}
                    >
                      Remove
                    </button>
                  </div>
                )}
              </article>
            ))}
          </div>
        )}
      </section>
    </div>
  );
}

export default WorkerFleetPanel;
