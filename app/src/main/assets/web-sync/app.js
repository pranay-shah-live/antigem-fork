import { renderQrSvg } from '/qr.js';

const state = {
  csrfToken: null,
  ws: null,
  termWs: null,
  pairWs: null,
  pairSessionId: null,
  pairQrJson: '',
  snapshot: null,
  mode: 'chat',
  search: '',
  pendingReqs: new Map(),
};

const $ = (id) => document.getElementById(id);

async function apiFetch(url, opts = {}) {
  const headers = new Headers(opts.headers || {});
  if (state.csrfToken && ['POST', 'PUT', 'PATCH', 'DELETE'].includes((opts.method || 'GET').toUpperCase())) {
    headers.set('X-WebSync-CSRF', state.csrfToken);
  }
  const res = await fetch(url, { ...opts, headers, credentials: 'same-origin' });
  const data = await res.json().catch(() => ({}));
  if (!res.ok) throw new Error(data.error || `HTTP ${res.status}`);
  return data;
}

function sendCmd(action, payload = {}) {
  return new Promise((resolve, reject) => {
    if (!state.ws || state.ws.readyState !== WebSocket.OPEN) {
      reject(new Error('Not connected to phone'));
      return;
    }
    const reqId = crypto.randomUUID ? crypto.randomUUID() : String(Date.now() + Math.random());
    state.pendingReqs.set(reqId, { resolve, reject });
    state.ws.send(JSON.stringify({ type: 'cmd', reqId, action, payload }));
    setTimeout(() => {
      if (state.pendingReqs.has(reqId)) {
        state.pendingReqs.delete(reqId);
        reject(new Error('Command timed out'));
      }
    }, 15000);
  });
}

// ---------------- Pairing ----------------
async function startPairing() {
  if (state.pairWs) { state.pairWs.close(); state.pairWs = null; }
  $('pair-status').textContent = 'Generating pairing session…';
  try {
    const info = await apiFetch('/api/web-sync/pair/init', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ deviceName: navigator.platform || 'Desktop Browser' }),
    });
    state.pairSessionId = info.pairSessionId;
    state.pairQrJson = JSON.stringify({ v: 1, id: info.pairSessionId, challenge: info.challenge });
    $('qr-container').innerHTML = renderQrSvg(state.pairQrJson);
    $('pair-status').textContent = 'Waiting for phone approval…';

    const proto = location.protocol === 'https:' ? 'wss:' : 'ws:';
    const ws = new WebSocket(`${proto}//${location.host}/ws/web-sync-pair?id=${encodeURIComponent(info.pairSessionId)}`);
    state.pairWs = ws;
    ws.onmessage = async (ev) => {
      const msg = JSON.parse(ev.data);
      if (msg.status === 'approved' && msg.claimToken) {
        $('pair-status').textContent = 'Approved! Linking…';
        const claimed = await apiFetch('/api/web-sync/pair/claim', {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({ pairSessionId: info.pairSessionId, claimToken: msg.claimToken }),
        });
        state.csrfToken = claimed.csrfToken;
        enterWorkspace();
      } else if (msg.status === 'denied') {
        $('pair-status').textContent = 'Pairing denied on phone.';
      } else if (msg.status === 'expired') {
        $('pair-status').textContent = 'Pairing expired. Click "Generate New QR / Code".';
      }
    };
  } catch (e) {
    $('pair-status').textContent = `Error: ${e.message}`;
  }
}

$('code-form').addEventListener('submit', async (e) => {
  e.preventDefault();
  const code = $('code-input').value.trim();
  if (!state.pairSessionId || code.length !== 6) return;
  try {
    const res = await apiFetch('/api/web-sync/pair/verify-code', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ pairSessionId: state.pairSessionId, code }),
    });
    state.csrfToken = res.csrfToken;
    enterWorkspace();
  } catch (err) {
    $('pair-status').textContent = err.message;
  }
});

$('btn-copy-qr').addEventListener('click', () => {
  if (state.pairQrJson) navigator.clipboard?.writeText(state.pairQrJson).catch(() => {});
});
$('btn-refresh-pair').addEventListener('click', startPairing);

// ---------------- Workspace & Sync ----------------
function enterWorkspace() {
  if (state.pairWs) { state.pairWs.close(); state.pairWs = null; }
  $('pairing-view').classList.add('hidden');
  $('workspace-view').classList.remove('hidden');
  connectSyncWs();
}

function connectSyncWs() {
  const proto = location.protocol === 'https:' ? 'wss:' : 'ws:';
  const ws = new WebSocket(`${proto}//${location.host}/ws/web-sync`);
  state.ws = ws;
  ws.onopen = () => {
    $('conn-dot').className = 'status-dot online';
    ws.send(JSON.stringify({ type: 'hello', lastSeq: state.snapshot?.seq || 0 }));
  };
  ws.onclose = () => {
    $('conn-dot').className = 'status-dot offline';
    setTimeout(connectSyncWs, 2500);
  };
  ws.onmessage = (ev) => {
    const msg = JSON.parse(ev.data);
    if (msg.type === 'snapshot') {
      state.snapshot = msg;
      renderAll();
    } else if (msg.type === 'event') {
      applyEvent(msg.topic, msg.payload);
    } else if (msg.type === 'ack') {
      const p = state.pendingReqs.get(msg.reqId);
      if (p) {
        state.pendingReqs.delete(msg.reqId);
        msg.ok ? p.resolve(msg.data) : p.reject(new Error(msg.error || 'Failed'));
      }
    }
  };
}

function applyEvent(topic, payload) {
  if (!state.snapshot) return;
  Object.assign(state.snapshot, payload);
  if (topic === 'conversations' || topic === 'pinned' || topic === 'current_conversation') renderSidebar();
  if (topic === 'messages' || topic === 'streaming' || topic === 'current_conversation') renderChat();
  if (topic === 'approvals') renderApprovals();
  if (topic === 'projects' || topic === 'active_project') renderProjects();
  if (topic === 'tabs' || topic === 'active_tab') renderIdeTabs();
  if (topic === 'settings' && !$('settings-modal').classList.contains('hidden')) renderSettings();
}

function renderAll() {
  if (!state.snapshot) return;
  $('phone-name').textContent = state.snapshot.phoneName || 'Android Phone';
  renderProjects();
  renderSidebar();
  renderChat();
  renderApprovals();
  renderIdeTabs();
}

function renderProjects() {
  const sel = $('project-select');
  const projects = state.snapshot?.projects || [];
  const active = state.snapshot?.activeProject?.path || '';
  sel.innerHTML = projects.map((p) => `<option value="${esc(p.path)}" ${p.path === active ? 'selected' : ''}>📁 ${esc(p.name)}</option>`).join('');
}

function renderSidebar() {
  const snap = state.snapshot;
  if (!snap) return;
  const pinnedSet = new Set(snap.pinnedIds || []);
  const q = state.search.toLowerCase();
  const convs = (snap.conversations || []).filter((c) => !q || (c.title || '').toLowerCase().includes(q));
  const curId = snap.currentConversation?.id;

  const renderItem = (c, isPinned) => `
    <li class="chat-item ${c.id === curId ? 'active' : ''}" data-id="${esc(c.id)}" data-agent="${esc(c.agent || 'AGY')}" draggable="${isPinned}">
      ${isPinned ? '<span class="drag-handle" title="Drag to reorder">⋮⋮</span>' : ''}
      <span class="title">${esc(c.title || 'New Chat')}</span>
      <button class="pin-btn" data-pin="${esc(c.id)}" title="${isPinned ? 'Unpin' : 'Pin'}">${isPinned ? '📌' : '☆'}</button>
    </li>`;

  $('pinned-list').innerHTML = convs.filter((c) => pinnedSet.has(c.id)).map((c) => renderItem(c, true)).join('');
  $('chat-list').innerHTML = convs.filter((c) => !pinnedSet.has(c.id)).map((c) => renderItem(c, false)).join('');
}

function renderChat() {
  const snap = state.snapshot;
  if (!snap) return;
  $('chat-title').textContent = snap.currentConversation?.title || 'New Chat';

  const agents = snap.enabledAgents || ['AGY'];
  $('agent-select').innerHTML = agents.map((a) => `<option value="${esc(a)}" ${a === snap.activeAgent ? 'selected' : ''}>${esc(a)}</option>`).join('');

  const models = snap.availableModels || [];
  $('model-select').innerHTML = models.map((m) => `<option value="${esc(m.id)}" ${m.id === snap.selectedModelId ? 'selected' : ''}>${esc(m.displayName || m.id)}</option>`).join('');
  $('thinking-select').value = snap.thinkingPreference || 'DEFAULT';

  $('btn-stop').classList.toggle('hidden', !snap.isStreaming);
  $('btn-send').classList.toggle('hidden', !!snap.isStreaming);

  const container = $('messages-container');
  const msgs = snap.messages || [];
  container.innerHTML = msgs.map((m) => `
    <div class="msg ${esc(m.role)}">
      <div class="msg-meta">${esc(m.role)}${m.modelId ? ' · ' + esc(m.modelId) : ''}</div>
      <div>${esc(m.content || '')}</div>
    </div>`).join('');
  container.scrollTop = container.scrollHeight;
}

function renderApprovals() {
  const list = state.snapshot?.pendingApprovals || [];
  const bar = $('approvals-bar');
  if (!list.length) { bar.classList.add('hidden'); bar.innerHTML = ''; return; }
  bar.classList.remove('hidden');
  bar.innerHTML = list.map((a) => `
    <div class="approval-row">
      <span><strong>Approval needed:</strong> <code>${esc(a.toolCall?.command || a.toolCall?.name || 'tool')}</code></span>
      <div style="display:flex;gap:6px">
        <button class="btn btn-primary btn-sm" data-approve="${esc(a.toolCall?.id)}">Approve</button>
        <button class="btn btn-danger btn-sm" data-reject="${esc(a.toolCall?.id)}">Reject</button>
      </div>
    </div>`).join('');
}

function renderIdeTabs() {
  const tabs = state.snapshot?.openTabs || [];
  const active = state.snapshot?.activeTabPath;
  $('ide-tabs').innerHTML = tabs.map((t) => `
    <div class="ide-tab ${t.path === active ? 'active' : ''}" data-tab="${esc(t.path)}" draggable="true">
      <span>${esc(t.name)}${t.isModified ? ' •' : ''}</span>
      <span data-close-tab="${esc(t.path)}" style="opacity:.7">✕</span>
    </div>`).join('');
}

function renderSettings() {
  const list = state.snapshot?.settings || [];
  $('settings-body').innerHTML = list.map((s) => {
    let ctrl = '';
    if (s.type === 'boolean') {
      ctrl = `<input type="checkbox" data-setting="${esc(s.key)}" ${s.value ? 'checked' : ''} />`;
    } else if (s.type === 'enum') {
      ctrl = `<select class="select-input compact" data-setting="${esc(s.key)}">${(s.options || []).map((o) => `<option value="${esc(o)}" ${o === s.value ? 'selected' : ''}>${esc(o)}</option>`).join('')}</select>`;
    } else {
      ctrl = `<input class="text-input" style="width:90px" type="number" step="${s.step || 0.05}" min="${s.min ?? ''}" max="${s.max ?? ''}" data-setting="${esc(s.key)}" value="${esc(String(s.value ?? ''))}" />`;
    }
    return `<div class="setting-row"><div><div><strong>${esc(s.title)}</strong></div><div class="muted small">${esc(s.description)}</div></div>${ctrl}</div>`;
  }).join('');
}

// ---------------- Interactions (Mouse, Keyboard, Drag & Drop) ----------------
document.querySelectorAll('.rail-btn[data-mode]').forEach((btn) => {
  btn.addEventListener('click', () => switchMode(btn.dataset.mode));
});

function switchMode(mode) {
  state.mode = mode;
  document.querySelectorAll('.rail-btn[data-mode]').forEach((b) => b.classList.toggle('active', b.dataset.mode === mode));
  document.querySelectorAll('.mode-panel').forEach((p) => p.classList.add('hidden'));
  $(`mode-${mode}`).classList.remove('hidden');
  if (mode === 'ide') loadIdeTree();
  if (mode === 'terminal') connectTerminalWs();
  if (mode === 'notes') loadNotes();
}

$('btn-new-chat').addEventListener('click', () => sendCmd('new_chat'));
$('project-select').addEventListener('change', (e) => sendCmd('switch_project', { path: e.target.value }));
$('chat-search').addEventListener('input', (e) => { state.search = e.target.value; renderSidebar(); });
$('agent-select').addEventListener('change', (e) => sendCmd('set_new_chat_agent', { agent: e.target.value }));
$('model-select').addEventListener('change', (e) => sendCmd('select_model', { modelId: e.target.value }));
$('thinking-select').addEventListener('change', (e) => sendCmd('set_thinking_preference', { preference: e.target.value }));
$('btn-stop').addEventListener('click', () => sendCmd('stop_streaming'));
$('btn-send').addEventListener('click', submitChat);

$('chat-input').addEventListener('keydown', (e) => {
  if (e.key === 'Enter' && !e.shiftKey) {
    e.preventDefault();
    submitChat();
  }
});

function submitChat() {
  const input = $('chat-input');
  const text = input.value.trim();
  if (!text) return;
  input.value = '';
  sendCmd('send_message', { content: text });
}

// Sidebar clicks & drag-reorder
['pinned-list', 'chat-list'].forEach((listId) => {
  $(listId).addEventListener('click', (e) => {
    const pin = e.target.closest('[data-pin]');
    if (pin) { e.stopPropagation(); sendCmd('toggle_pin', { id: pin.dataset.pin }); return; }
    const item = e.target.closest('.chat-item');
    if (item) sendCmd('select_conversation', { id: item.dataset.id, agent: item.dataset.agent });
  });
});

// Approvals
$('approvals-bar').addEventListener('click', (e) => {
  const app = e.target.closest('[data-approve]');
  if (app) sendCmd('approve_tool', { toolId: app.dataset.approve });
  const rej = e.target.closest('[data-reject]');
  if (rej) sendCmd('reject_tool', { toolId: rej.dataset.reject });
});

// Chat actions
$('btn-fork-chat').addEventListener('click', () => {
  const id = state.snapshot?.currentConversation?.id;
  if (id) sendCmd('fork_conversation', { id });
});
$('btn-delete-chat').addEventListener('click', () => {
  const id = state.snapshot?.currentConversation?.id;
  if (id) sendCmd('delete_conversation', { id });
});
$('btn-rename-chat').addEventListener('click', () => {
  const cur = state.snapshot?.currentConversation;
  if (!cur) return;
  openPrompt('Rename Chat', cur.title || '', (val) => sendCmd('rename_conversation', { id: cur.id, title: val }));
});

// File drag-and-drop upload onto composer
const dropzone = $('composer-dropzone');
dropzone.addEventListener('dragover', (e) => { e.preventDefault(); dropzone.classList.add('dragover'); });
dropzone.addEventListener('dragleave', () => dropzone.classList.remove('dragover'));
dropzone.addEventListener('drop', (e) => {
  e.preventDefault();
  dropzone.classList.remove('dragover');
  if (e.dataTransfer?.files?.length) uploadFilesToPhone(e.dataTransfer.files);
});
$('file-upload-input').addEventListener('change', (e) => {
  if (e.target.files?.length) uploadFilesToPhone(e.target.files);
});

async function uploadFilesToPhone(files) {
  for (const file of files) {
    const form = new FormData();
    form.append('file', file);
    await apiFetch('/proxy/bridge/api/upload', { method: 'POST', body: form }).catch(() => {});
  }
}

// Draggable left splitter
let draggingSplitter = false;
$('splitter-left').addEventListener('mousedown', () => { draggingSplitter = true; });
window.addEventListener('mousemove', (e) => {
  if (!draggingSplitter) return;
  const w = Math.max(200, Math.min(480, e.clientX - 52));
  $('left-sidebar').style.width = `${w}px`;
});
window.addEventListener('mouseup', () => { draggingSplitter = false; });

// IDE
async function loadIdeTree() {
  const proj = state.snapshot?.activeProject?.path || '';
  const data = await apiFetch(`/proxy/bridge/api/tree?dir=${encodeURIComponent(proj)}`).catch(() => ({ entries: [] }));
  const items = data.entries || data.files || [];
  $('ide-tree').innerHTML = items.map((f) => `<div class="tree-item" data-path="${esc(f.path || f)}">📄 ${esc(f.name || f)}</div>`).join('');
}
$('ide-tree').addEventListener('click', async (e) => {
  const item = e.target.closest('.tree-item');
  if (!item) return;
  const path = item.dataset.path;
  const data = await apiFetch(`/proxy/bridge/api/file/read?path=${encodeURIComponent(path)}`).catch(() => null);
  if (data) $('ide-editor').value = data.content || '';
  sendCmd('select_tab', { path });
});
$('btn-save-file').addEventListener('click', async () => {
  const path = state.snapshot?.activeTabPath;
  if (!path) return;
  await apiFetch('/proxy/bridge/api/file/save', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ path, content: $('ide-editor').value }),
  });
});

// Terminal
function connectTerminalWs() {
  if (state.termWs && state.termWs.readyState === WebSocket.OPEN) return;
  const proto = location.protocol === 'https:' ? 'wss:' : 'ws:';
  const ws = new WebSocket(`${proto}//${location.host}/ws/web-sync/terminal`);
  state.termWs = ws;
  ws.onmessage = (ev) => {
    const msg = JSON.parse(ev.data);
    if (msg.type === 'output') {
      const pre = $('term-output');
      pre.textContent += msg.data;
      pre.scrollTop = pre.scrollHeight;
    } else if (msg.type === 'sessions') {
      $('term-tabs').innerHTML = (msg.sessions || []).map((s) => `<div class="ide-tab ${s.active ? 'active' : ''}" data-term="${esc(s.id)}">${esc(s.title)}</div>`).join('');
    }
  };
}
$('term-input-form').addEventListener('submit', (e) => {
  e.preventDefault();
  const v = $('term-input').value;
  $('term-input').value = '';
  state.termWs?.send(JSON.stringify({ type: 'input', data: v + '\n' }));
});
$('btn-new-term').addEventListener('click', () => state.termWs?.send(JSON.stringify({ type: 'create' })));

// Notes
async function loadNotes() {
  const res = await sendCmd('notes_list').catch(() => ({ notes: [] }));
  $('notes-list').innerHTML = (res.notes || []).map((n) => `<div class="note-card"><strong>${esc(n.title || 'Untitled')}</strong><p class="small muted">${esc(n.text || '')}</p></div>`).join('');
}
$('btn-refresh-notes').addEventListener('click', loadNotes);

// Settings & Modals
$('btn-open-settings').addEventListener('click', () => { renderSettings(); $('settings-modal').classList.remove('hidden'); });
$('btn-close-settings').addEventListener('click', () => $('settings-modal').classList.add('hidden'));
$('settings-body').addEventListener('change', (e) => {
  const key = e.target.dataset.setting;
  if (!key) return;
  const val = e.target.type === 'checkbox' ? e.target.checked : e.target.value;
  sendCmd('update_setting', { key, value: val });
});

$('btn-logout').addEventListener('click', async () => {
  await apiFetch('/api/web-sync/auth/logout', { method: 'POST' }).catch(() => {});
  location.reload();
});

let promptCb = null;
function openPrompt(title, initial, cb) {
  promptCb = cb;
  $('prompt-title').textContent = title;
  $('prompt-input').value = initial;
  $('prompt-modal').classList.remove('hidden');
  $('prompt-input').focus();
}
$('prompt-form').addEventListener('submit', (e) => {
  e.preventDefault();
  $('prompt-modal').classList.add('hidden');
  if (promptCb) promptCb($('prompt-input').value);
});
$('btn-close-prompt').addEventListener('click', () => $('prompt-modal').classList.add('hidden'));
$('btn-cancel-prompt').addEventListener('click', () => $('prompt-modal').classList.add('hidden'));

// Global keyboard shortcuts
window.addEventListener('keydown', (e) => {
  if (e.key === 'Escape') {
    $('settings-modal').classList.add('hidden');
    $('prompt-modal').classList.add('hidden');
  }
  if ((e.ctrlKey || e.metaKey) && ['1', '2', '3', '4'].includes(e.key)) {
    e.preventDefault();
    switchMode(['chat', 'ide', 'terminal', 'notes'][Number(e.key) - 1]);
  }
});

function esc(s) {
  return String(s).replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
}

// Boot: check if already authenticated via HttpOnly cookie
(async function boot() {
  try {
    const me = await apiFetch('/api/web-sync/auth/me');
    state.csrfToken = me.csrfToken;
    enterWorkspace();
  } catch {
    startPairing();
  }
})();
