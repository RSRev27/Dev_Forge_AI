const TOKEN_KEY = "devforge.authToken";
const USER_KEY = "devforge.authUser";

export function getToken() {
  return localStorage.getItem(TOKEN_KEY) || "";
}

export function getStoredUser() {
  const raw = localStorage.getItem(USER_KEY);

  if (!raw) {
    return null;
  }

  try {
    return JSON.parse(raw);
  } catch {
    // A corrupted entry should log the user out rather than crash the app on boot.
    return null;
  }
}

export function storeSession(token, user) {
  localStorage.setItem(TOKEN_KEY, token);
  localStorage.setItem(USER_KEY, JSON.stringify(user));
}

export function clearSession() {
  localStorage.removeItem(TOKEN_KEY);
  localStorage.removeItem(USER_KEY);
}

export function canSubmitPrompts(user) {
  return user?.role === "ADMIN" || user?.role === "OPERATOR";
}

export function canManageWorkers(user) {
  return user?.role === "ADMIN";
}

export function canManageUsers(user) {
  return user?.role === "ADMIN";
}
