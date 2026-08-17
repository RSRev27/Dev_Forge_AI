import { useState } from "react";
import { formatDateTime } from "../utils/format";

function ConversationSidebar({
  conversations,
  activeConversationId,
  canManage,
  onSelectConversation,
  onNewConversation,
  onRenameConversation,
  onDeleteConversation,
}) {
  const [editingId, setEditingId] = useState(null);
  const [editingTitle, setEditingTitle] = useState("");

  function startRenaming(conversation) {
    setEditingId(conversation.id);
    setEditingTitle(conversation.title || "");
  }

  function cancelRenaming() {
    setEditingId(null);
    setEditingTitle("");
  }

  function saveRenaming(conversationId) {
    if (editingTitle.trim()) {
      onRenameConversation(conversationId, editingTitle.trim());
    }

    cancelRenaming();
  }

  function confirmDelete(conversationId) {
    if (window.confirm("Delete this conversation? This cannot be undone.")) {
      onDeleteConversation(conversationId);
    }
  }

  return (
    <aside className="sidebar">
      <div className="sidebar-header">
        <h2>Conversations</h2>
        {canManage && (
          <button type="button" className="secondary-button" onClick={onNewConversation}>
            + New
          </button>
        )}
      </div>

      {conversations.length === 0 ? (
        <p className="empty-state">No conversations yet.</p>
      ) : (
        <ul className="conversation-list">
          {conversations.map((conversation) => (
            <li
              key={conversation.id}
              className={
                conversation.id === activeConversationId
                  ? "conversation-item active"
                  : "conversation-item"
              }
            >
              {editingId === conversation.id ? (
                <div className="conversation-rename-form">
                  <input
                    autoFocus
                    aria-label="Conversation title"
                    value={editingTitle}
                    onChange={(event) => setEditingTitle(event.target.value)}
                  />
                  <div className="conversation-rename-actions">
                    <button type="button" onClick={() => saveRenaming(conversation.id)}>
                      Save
                    </button>
                    <button type="button" className="secondary-button" onClick={cancelRenaming}>
                      Cancel
                    </button>
                  </div>
                </div>
              ) : (
                <button
                  type="button"
                  className="conversation-title-button"
                  onClick={() => onSelectConversation(conversation.id)}
                >
                  <span className="conversation-title">
                    {conversation.title || "Untitled conversation"}
                  </span>
                  <span className="conversation-meta">
                    {conversation.messageCount}{" "}
                    {conversation.messageCount === 1 ? "message" : "messages"} ·{" "}
                    {formatDateTime(conversation.lastActivityAt)}
                  </span>
                </button>
              )}

              {editingId === conversation.id || !canManage ? null : (
                <div className="conversation-actions">
                  <button
                    type="button"
                    className="icon-button"
                    onClick={() => startRenaming(conversation)}
                  >
                    Rename
                  </button>
                  <button
                    type="button"
                    className="icon-button danger"
                    onClick={() => confirmDelete(conversation.id)}
                  >
                    Delete
                  </button>
                </div>
              )}
            </li>
          ))}
        </ul>
      )}
    </aside>
  );
}

export default ConversationSidebar;
