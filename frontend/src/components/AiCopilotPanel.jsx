import { useEffect, useState } from 'react';
import apiClient from '../api/client';
import ConfirmDialog from './ConfirmDialog';

export default function AiCopilotPanel() {
  const [status, setStatus] = useState(null);
  const [conversations, setConversations] = useState([]);
  const [activeConvId, setActiveConvId] = useState(null);
  const [messages, setMessages] = useState([]);
  const [input, setInput] = useState('');
  const [loading, setLoading] = useState(true);
  const [sending, setSending] = useState(false);
  const [streamingPreview, setStreamingPreview] = useState('');
  const [error, setError] = useState('');
  const [deleteTarget, setDeleteTarget] = useState(null);

  const selectConversation = async (convId) => {
    setActiveConvId(convId);
    setError('');
    try {
      const res = await apiClient.get(`/admin/ai/conversations/${convId}`);
      setMessages(res.data.data?.messages || []);
    } catch {
      setError('Could not load conversation history.');
    }
  };

  const loadConversations = async () => {
    setLoading(true);
    setError('');
    try {
      const [statRes, convRes] = await Promise.all([
        apiClient.get('/admin/ai/status'),
        apiClient.get('/admin/ai/conversations')
      ]);
      setStatus(statRes.data.data);
      const list = convRes.data.data || [];
      setConversations(list);
      if (list.length > 0 && !activeConvId) {
        await selectConversation(list[0].id);
      }
    } catch {
      setError('Unable to reach AI Operations Assistant.');
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    loadConversations();
  }, []);

  const startNewConversation = async () => {
    setError('');
    try {
      const res = await apiClient.post('/admin/ai/conversations', null, {
        params: { title: 'New Operations Chat' }
      });
      const conv = res.data.data;
      setConversations((prev) => [conv, ...prev]);
      setActiveConvId(conv.id);
      setMessages([]);
    } catch {
      setError('Failed to create new conversation.');
    }
  };

  const handleDeleteConversation = async () => {
    if (!deleteTarget) return;
    try {
      await apiClient.delete(`/admin/ai/conversations/${deleteTarget.id}`);
      const remaining = conversations.filter((c) => c.id !== deleteTarget.id);
      setConversations(remaining);
      if (activeConvId === deleteTarget.id) {
        if (remaining.length > 0) {
          await selectConversation(remaining[0].id);
        } else {
          setActiveConvId(null);
          setMessages([]);
        }
      }
      setDeleteTarget(null);
    } catch {
      setError('Failed to delete conversation.');
      setDeleteTarget(null);
    }
  };

  const sendMessage = async (textToSend) => {
    const trimmed = (textToSend ?? input).trim();
    if (!trimmed || sending) return;
    setError('');
    setSending(true);
    setStreamingPreview('');
    if (!textToSend) setInput('');

    const optimisticUserMsg = {
      id: `temp-${Date.now()}`,
      senderRole: 'USER',
      content: trimmed,
      createdAt: new Date().toISOString()
    };
    setMessages((prev) => [...prev, optimisticUserMsg]);

    try {
      const token = localStorage.getItem('dispatchx_token');
      const baseURL = import.meta.env.VITE_API_BASE_URL || '/api/v1';
      const resp = await fetch(`${baseURL}/admin/ai/chat/stream`, {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          ...(token ? { Authorization: `Bearer ${token}` } : {})
        },
        body: JSON.stringify({ conversationId: activeConvId, message: trimmed })
      });

      if (!resp.ok || !resp.body) {
        throw new Error(`HTTP ${resp.status}`);
      }

      const reader = resp.body.getReader();
      const decoder = new TextDecoder();
      let buffer = '';
      let finalPayload = null;

      while (true) {
        const { value, done } = await reader.read();
        if (done) break;
        buffer += decoder.decode(value, { stream: true });
        const events = buffer.split('\n\n');
        buffer = events.pop() || '';

        for (const evt of events) {
          const lines = evt.split('\n');
          const eventLine = lines.find((l) => l.startsWith('event:'));
          const dataLines = lines.filter((l) => l.startsWith('data:')).map((l) => l.slice(5).trim());
          const eventName = eventLine ? eventLine.slice(6).trim() : 'message';
          const rawData = dataLines.join('\n');

          if (eventName === 'chunk') {
            setStreamingPreview((prev) => prev + rawData);
          } else if (eventName === 'done' && rawData) {
            finalPayload = JSON.parse(rawData);
          }
        }
      }

      setStreamingPreview('');
      if (finalPayload) {
        setActiveConvId(finalPayload.conversationId);
        await selectConversation(finalPayload.conversationId);
        const convListRes = await apiClient.get('/admin/ai/conversations');
        setConversations(convListRes.data.data || []);
      }
    } catch {
      try {
        const fallbackRes = await apiClient.post('/admin/ai/chat', {
          conversationId: activeConvId,
          message: trimmed
        });
        const msg = fallbackRes.data.data;
        setActiveConvId(msg.conversationId);
        await selectConversation(msg.conversationId);
      } catch (err) {
        setError(err.response?.data?.message || 'AI Assistant request failed.');
      }
    } finally {
      setStreamingPreview('');
      setSending(false);
    }
  };

  return (
    <div className="chat-layout">
      <aside className="card" style={{ padding: '1rem' }}>
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '0.75rem' }}>
          <strong style={{ fontSize: '0.9rem' }}>Conversations</strong>
          <button type="button" className="btn btn-sm btn-primary" onClick={startNewConversation}>
            + New
          </button>
        </div>

        {loading ? (
          <div className="loading-state" role="status" style={{ padding: '0.75rem' }}>
            <span className="spinner" aria-hidden="true" />
            <span>Loading history...</span>
          </div>
        ) : conversations.length === 0 ? (
          <p style={{ fontSize: '0.82rem', color: '#64748b' }}>Start a conversation to store audit history.</p>
        ) : (
          <div style={{ display: 'grid', gap: '0.45rem', maxHeight: '420px', overflowY: 'auto' }}>
            {conversations.map((c) => (
              <div
                key={c.id}
                role="button"
                tabIndex={0}
                aria-pressed={activeConvId === c.id}
                onClick={() => selectConversation(c.id)}
                onKeyDown={(e) => {
                  if (e.key === 'Enter' || e.key === ' ') {
                    e.preventDefault();
                    selectConversation(c.id);
                  }
                }}
                className={`conv-item ${activeConvId === c.id ? 'active' : ''}`}
                style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: '0.5rem', overflow: 'hidden' }}
              >
                <div style={{ flex: 1, minWidth: 0 }}>
                  <div style={{ fontSize: '0.84rem', fontWeight: 600, overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>
                    {c.title}
                  </div>
                  <div style={{ fontSize: '0.72rem', color: '#64748b' }}>
                    {new Date(c.updatedAt).toLocaleTimeString()}
                  </div>
                </div>
                <button
                  type="button"
                  aria-label={`Delete conversation ${c.title}`}
                  className="btn btn-sm btn-secondary"
                  style={{ flexShrink: 0 }}
                  onClick={(e) => {
                    e.stopPropagation();
                    setDeleteTarget(c);
                  }}
                >
                  &times;
                </button>
              </div>
            ))}
          </div>
        )}
      </aside>

      <section className="card" style={{ display: 'flex', flexDirection: 'column', minHeight: '520px' }}>
        <div className="section-header-inline" style={{ paddingBottom: '0.75rem', borderBottom: '1px solid #e2e8f0' }}>
          <div>
            <h2 style={{ fontSize: '1.05rem' }}>DispatchX AI Operations Copilot</h2>
            <p style={{ fontSize: '0.8rem', color: '#64748b' }}>
              Read-only operational assistant backed by 11 authorized Spring AI tool queries.
            </p>
          </div>
          {status && (
            <span className={`status-badge ${status.llmConfigured ? 'status-green' : 'status-indigo'}`}>
              {status.llmConfigured
                ? `LIVE LLM: ${status.activeMode} (${status.modelName})`
                : `DEMO MODE: ${status.activeMode} (No External LLM Key)`}
            </span>
          )}
        </div>

        {status && !status.llmConfigured && (
          <div
            style={{
              background: '#eef2ff',
              color: '#3730a3',
              border: '1px solid #c7d2fe',
              borderRadius: '8px',
              padding: '0.55rem 0.8rem',
              fontSize: '0.8rem',
              marginBottom: '0.5rem'
            }}
          >
            Running in <strong>Deterministic Demo Mode</strong>: answers query real PostgreSQL state through
            controlled backend tools without external LLM API billing.
          </div>
        )}

        {error && (
          <div className="alert-error" role="alert" style={{ marginTop: '0.5rem' }}>
            {error}
          </div>
        )}

        <div className="chat-messages" aria-live="polite">
          {messages.length === 0 && !streamingPreview && (
            <div style={{ color: '#64748b', fontSize: '0.88rem', padding: '1rem 0' }}>
              Ask about delayed orders, order ETAs, partner workloads, store prep bottlenecks, or failed payments.
            </div>
          )}

          {messages.map((m) => (
            <div key={m.id} className={`chat-bubble ${m.senderRole === 'USER' ? 'user' : 'assistant'}`}>
              <div style={{ whiteSpace: 'pre-wrap', fontSize: '0.88rem' }}>{m.content}</div>
              <div className="chat-meta">
                <span>{new Date(m.createdAt).toLocaleTimeString()}</span>
                {m.responseMode && <span className="mono">{m.responseMode}</span>}
                {m.toolsInvoked?.length > 0 && (
                  <span className="mono">Tools: {m.toolsInvoked.join(', ')}</span>
                )}
              </div>
            </div>
          ))}

          {streamingPreview && (
            <div className="chat-bubble assistant">
              <div style={{ whiteSpace: 'pre-wrap', fontSize: '0.88rem' }}>{streamingPreview}</div>
              <div className="chat-meta">Streaming SSE response...</div>
            </div>
          )}

          {sending && !streamingPreview && (
            <div style={{ fontSize: '0.84rem', color: '#64748b', padding: '0.5rem 0', display: 'flex', alignItems: 'center', gap: '0.5rem' }}>
              <span className="spinner" aria-hidden="true" />
              <span>Querying authorized DispatchX tools...</span>
            </div>
          )}
        </div>

        {status?.suggestedQuestions?.length > 0 && (
          <div style={{ display: 'flex', flexWrap: 'wrap', gap: '0.4rem', margin: '0.6rem 0' }}>
            {status.suggestedQuestions.map((q) => (
              <button
                key={q}
                type="button"
                className="btn-chip"
                disabled={sending}
                onClick={() => sendMessage(q)}
              >
                {q}
              </button>
            ))}
          </div>
        )}

        <form
          onSubmit={(e) => {
            e.preventDefault();
            sendMessage();
          }}
          style={{ display: 'flex', gap: '0.6rem', marginTop: 'auto', paddingTop: '0.75rem', borderTop: '1px solid #e2e8f0' }}
        >
          <input
            aria-label="Ask AI Operations Assistant"
            className="input"
            style={{ flex: 1 }}
            value={input}
            onChange={(e) => setInput(e.target.value)}
            placeholder="Ask e.g. 'What is the ETA for order #1?' or 'Which delivery partners are overloaded?'"
            disabled={sending}
          />
          <button type="submit" className="btn btn-primary" disabled={sending || !input.trim()}>
            {sending ? 'Sending...' : 'Send'}
          </button>
        </form>
      </section>

      <ConfirmDialog
        open={Boolean(deleteTarget)}
        title="Delete Conversation?"
        message={`Delete "${deleteTarget?.title || 'conversation'}" and all its saved operational messages?`}
        confirmLabel="Delete"
        onConfirm={handleDeleteConversation}
        onCancel={() => setDeleteTarget(null)}
      />
    </div>
  );
}
