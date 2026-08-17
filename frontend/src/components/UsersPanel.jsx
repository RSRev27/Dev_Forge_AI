import { useState } from "react";
import { formatDateTime } from "../utils/format";

const ROLES = ["VIEWER", "OPERATOR", "ADMIN"];

const defaultNewUser = {
  username: "",
  password: "",
  role: "VIEWER",
};

function UsersPanel({ users, currentUsername, onCreateUser, onUpdateRole, onDeleteUser }) {
  const [newUser, setNewUser] = useState(defaultNewUser);

  async function handleCreate(event) {
    event.preventDefault();

    await onCreateUser({
      username: newUser.username.trim(),
      password: newUser.password,
      role: newUser.role,
    });

    setNewUser(defaultNewUser);
  }

  function confirmDelete(username) {
    if (window.confirm(`Delete user "${username}"? This cannot be undone.`)) {
      onDeleteUser(username);
    }
  }

  return (
    <div className="fleet-panel">
      <section className="card">
        <div className="section-heading">
          <div>
            <p className="eyebrow">Access</p>
            <h2>Add User</h2>
          </div>
        </div>

        <form className="form" onSubmit={handleCreate}>
          <div className="form-row">
            <input
              placeholder="Username"
              value={newUser.username}
              onChange={(event) => setNewUser({ ...newUser, username: event.target.value })}
            />

            <input
              type="password"
              placeholder="Password (min 8 characters)"
              autoComplete="new-password"
              value={newUser.password}
              onChange={(event) => setNewUser({ ...newUser, password: event.target.value })}
            />
          </div>

          <select
            aria-label="New user role"
            value={newUser.role}
            onChange={(event) => setNewUser({ ...newUser, role: event.target.value })}
          >
            {ROLES.map((role) => (
              <option key={role} value={role}>
                {role}
              </option>
            ))}
          </select>

          <button type="submit">Create User</button>
        </form>
      </section>

      <section className="card wide">
        <div className="section-heading">
          <div>
            <p className="eyebrow">Access</p>
            <h2>Users</h2>
          </div>
        </div>

        {users.length === 0 ? (
          <p className="empty-state">No users found.</p>
        ) : (
          <div className="worker-grid">
            {users.map((user) => (
              <article key={user.username} className="worker-card">
                <div className="card-title-row">
                  <h3>{user.username}</h3>
                  <span className="badge">{user.role}</span>
                </div>

                <div className="worker-detail">
                  <span>Created</span>
                  <strong>{formatDateTime(user.createdAt)}</strong>
                </div>

                <div className="worker-detail">
                  <span>Role</span>
                  <select
                    aria-label={`Role for ${user.username}`}
                    value={user.role}
                    onChange={(event) => onUpdateRole(user.username, event.target.value)}
                  >
                    {ROLES.map((role) => (
                      <option key={role} value={role}>
                        {role}
                      </option>
                    ))}
                  </select>
                </div>

                <div className="actions">
                  {user.username === currentUsername ? (
                    <span className="self-note">This is you</span>
                  ) : (
                    <button
                      type="button"
                      className="danger-button"
                      onClick={() => confirmDelete(user.username)}
                    >
                      Remove
                    </button>
                  )}
                </div>
              </article>
            ))}
          </div>
        )}
      </section>
    </div>
  );
}

export default UsersPanel;
