import { useState } from "react";

function LoginPage({ onLogin }) {
  const [username, setUsername] = useState("");
  const [password, setPassword] = useState("");
  const [error, setError] = useState("");
  const [isSubmitting, setIsSubmitting] = useState(false);

  async function handleSubmit(event) {
    event.preventDefault();

    if (!username.trim() || !password) {
      setError("Enter both a username and a password.");
      return;
    }

    setIsSubmitting(true);
    setError("");

    try {
      await onLogin(username.trim(), password);
    } catch {
      // The backend deliberately returns the same message for an unknown user and a wrong
      // password, so there is nothing more specific to show here.
      setError("Invalid username or password.");
      setPassword("");
    } finally {
      setIsSubmitting(false);
    }
  }

  return (
    <div className="login-page">
      <div className="login-card">
        <img className="brand-logo" src="/devforge-logo.svg" alt="DevForge AI logo" />
        <p className="eyebrow">Distributed AI control plane</p>
        <h1>DevForge AI</h1>
        <p className="login-subtitle">Sign in to continue.</p>

        <form className="form" onSubmit={handleSubmit}>
          <label className="field-label" htmlFor="login-username">
            Username
          </label>
          <input
            id="login-username"
            autoComplete="username"
            value={username}
            onChange={(event) => setUsername(event.target.value)}
          />

          <label className="field-label" htmlFor="login-password">
            Password
          </label>
          <input
            id="login-password"
            type="password"
            autoComplete="current-password"
            value={password}
            onChange={(event) => setPassword(event.target.value)}
          />

          {error && <p className="login-error">{error}</p>}

          <button type="submit" disabled={isSubmitting}>
            {isSubmitting ? "Signing in..." : "Sign In"}
          </button>
        </form>
      </div>
    </div>
  );
}

export default LoginPage;
