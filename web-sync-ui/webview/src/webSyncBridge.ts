// Bridge between AntiGem Web Sync Gateway (/ws/web-sync + /api/web-sync/*)
// and the SolidJS UI's HostToView / ViewToHost protocol.
import type { AgentKind, AiModel, ChatMessage, Conversation } from '@shared/model';
import type {
  AgentStatus,
  ApprovalView,
  HostToView,
  SettingsPage,
  SettingItem,
  UiPrefs,
  ViewToHost,
  WorkspaceFolder,
} from '@shared/protocol';

type Listener = (msg: HostToView) => void;

const UI_PREFS_KEY = 'antigem-websync-uiprefs';

function loadUiPrefs(): UiPrefs {
  try {
    const raw = localStorage.getItem(UI_PREFS_KEY);
    if (raw) return JSON.parse(raw) as UiPrefs;
  } catch {
    /* ignore */
  }
  return {
    theme: 'claude-dark',
  } as UiPrefs;
}

function saveUiPrefs(prefs: UiPrefs) {
  try {
    localStorage.setItem(UI_PREFS_KEY, JSON.stringify(prefs));
  } catch {
    /* ignore */
  }
}

function toAgentKind(raw: unknown): AgentKind {
  const up = String(raw || 'AGY').toUpperCase();
  if (up === 'CLAUDE' || up === 'OPENCODE' || up === 'CODEX' || up === 'AGY') return up;
  return 'AGY';
}

function mapApproval(item: any, agent: AgentKind): ApprovalView {
  const tc = item?.toolCall || {};
  const id = String(tc.id || item?.messageId || Math.random().toString(36).slice(2));
  return {
    key: id,
    agent,
    icon: tc.toolType === 'BASH' ? 'terminal' : tc.toolType === 'EDIT_FILE' ? 'edit' : 'shield',
    title: String(tc.name || tc.toolType || 'Tool Approval'),
    subtitle: tc.command ? String(tc.command) : null,
    target: null,
    preview: tc.output ? String(tc.output) : null,
    markdown: null,
    reason: null,
    primary: { id: 'approve', label: 'Allow' },
    secondary: [],
    always: [],
    denyLabel: 'Deny',
    denyPlaceholder: 'Reason (optional)',
  };
}

export class WebSyncBridge {
  private ws: WebSocket | null = null;
  private listeners = new Set<Listener>();
  private reconnectTimer: number | null = null;
  private pingTimer: number | null = null;
  private lastSeq = 0;
  private started = false;
  private csrfToken = '';

  // Cached snapshot state for incremental event merges & settings synthesis
  private activeAgent: AgentKind = 'AGY';
  private enabledAgents: AgentKind[] = ['AGY', 'CLAUDE', 'OPENCODE', 'CODEX'];
  private conversations: Conversation[] = [];
  private currentConversation: Conversation | null = null;
  private messages: ChatMessage[] = [];
  private isStreaming = false;
  private isLoading = false;
  private conversationError: string | null = null;
  private availableModels: AiModel[] = [];
  private selectedModelId = '';
  private thinkingPreference = 'DEFAULT';
  private pendingApprovals: ApprovalView[] = [];
  private workspaceFolders: WorkspaceFolder[] = [];
  private settingsMap: Record<string, any> = {};
  private settingsOpen = false;
  private currentSettingsPage = 'root';
  private uiPrefs: UiPrefs = loadUiPrefs();

  setCsrfToken(token: string) {
    this.csrfToken = token;
  }

  getCsrfToken(): string {
    return this.csrfToken;
  }

  onMessage(l: Listener): () => void {
    this.listeners.add(l);
    return () => this.listeners.delete(l);
  }

  private emit(msg: HostToView) {
    this.listeners.forEach((l) => l(msg));
  }

  connect() {
    if (this.started && this.ws && (this.ws.readyState === WebSocket.OPEN || this.ws.readyState === WebSocket.CONNECTING)) {
      return;
    }
    this.started = true;
    const proto = location.protocol === 'https:' ? 'wss:' : 'ws:';
    const ws = new WebSocket(`${proto}//${location.host}/ws/web-sync`);
    this.ws = ws;

    ws.onopen = () => {
      ws.send(JSON.stringify({ type: 'hello', lastSeq: this.lastSeq }));
      if (this.pingTimer) clearInterval(this.pingTimer);
      this.pingTimer = window.setInterval(() => {
        if (this.ws?.readyState === WebSocket.OPEN) {
          this.ws.send(JSON.stringify({ type: 'ping' }));
        }
      }, 25000);
    };

    ws.onmessage = (ev) => {
      try {
        const msg = JSON.parse(String(ev.data));
        this.handleServerMessage(msg);
      } catch {
        /* ignore malformed frame */
      }
    };

    ws.onclose = () => {
      if (this.pingTimer) {
        clearInterval(this.pingTimer);
        this.pingTimer = null;
      }
      if (this.started) {
        this.reconnectTimer = window.setTimeout(() => this.connect(), 1500);
      }
    };
  }

  disconnect() {
    this.started = false;
    if (this.reconnectTimer) {
      clearTimeout(this.reconnectTimer);
      this.reconnectTimer = null;
    }
    if (this.pingTimer) {
      clearInterval(this.pingTimer);
      this.pingTimer = null;
    }
    this.ws?.close();
    this.ws = null;
  }

  private sendCmd(action: string, payload: Record<string, unknown> = {}) {
    const reqId = (crypto as any).randomUUID ? crypto.randomUUID() : Math.random().toString(36).slice(2);
    const frame = JSON.stringify({ type: 'cmd', reqId, action, payload });
    if (this.ws?.readyState === WebSocket.OPEN) {
      this.ws.send(frame);
    } else {
      fetch('/api/web-sync/cmd', {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          'X-WebSync-CSRF': this.csrfToken,
        },
        body: JSON.stringify({ action, payload }),
      }).catch(() => {});
    }
  }

  private handleServerMessage(msg: any) {
    if (typeof msg.seq === 'number') this.lastSeq = msg.seq;

    if (msg.type === 'snapshot') {
      this.activeAgent = toAgentKind(msg.activeAgent || msg.newChatAgent);
      this.enabledAgents = Array.isArray(msg.enabledAgents)
        ? msg.enabledAgents.map(toAgentKind)
        : ['AGY', 'CLAUDE', 'OPENCODE', 'CODEX'];
      this.conversations = Array.isArray(msg.conversations) ? msg.conversations : [];
      this.currentConversation = msg.currentConversation || null;
      this.messages = Array.isArray(msg.messages) ? msg.messages : [];
      this.isStreaming = Boolean(msg.isStreaming);
      this.isLoading = Boolean(msg.isLoadingConversation);
      this.conversationError = msg.conversationError || null;
      this.availableModels = Array.isArray(msg.availableModels) ? msg.availableModels : [];
      this.selectedModelId = String(msg.selectedModelId || '');
      this.thinkingPreference = String(msg.thinkingPreference || 'DEFAULT');
      this.pendingApprovals = Array.isArray(msg.pendingApprovals)
        ? msg.pendingApprovals.map((a: any) => mapApproval(a, this.activeAgent))
        : [];
      this.workspaceFolders = Array.isArray(msg.projects)
        ? msg.projects.map((p: any) => ({
            name: String(p.name || p.path || 'Project'),
            path: String(p.path || ''),
            uri: p.path ? `file://${p.path}` : '',
          }))
        : [];
      if (msg.settings && typeof msg.settings === 'object') {
        this.settingsMap = msg.settings;
      }

      this.emit({ type: 'uiPrefs', prefs: this.uiPrefs });
      this.emit({
        type: 'init',
        viewKind: 'browser',
        workspaceFolders: this.workspaceFolders,
        conversationId: this.currentConversation?.id || null,
        defaultAgent: this.activeAgent,
      });
      this.emitAgents();
      this.emit({ type: 'conversations', conversations: this.conversations });
      this.emitModels();
      this.emitChat(true);
      if (this.settingsOpen) this.emitSettingsPage(this.currentSettingsPage);
      return;
    }

    if (msg.type === 'event') {
      const p = msg.payload || {};
      switch (msg.topic) {
        case 'conversations':
          this.conversations = Array.isArray(p.conversations) ? p.conversations : [];
          this.emit({ type: 'conversations', conversations: this.conversations });
          break;
        case 'current_conversation':
          this.currentConversation = p.currentConversation || null;
          if (this.currentConversation?.agent) {
            this.activeAgent = toAgentKind(this.currentConversation.agent);
          }
          this.emitChat(true);
          break;
        case 'messages':
          this.messages = Array.isArray(p.messages) ? p.messages : [];
          this.emitChat(true);
          break;
        case 'streaming':
          this.isStreaming = Boolean(p.isStreaming);
          this.emitChat(false);
          break;
        case 'approvals':
          this.pendingApprovals = Array.isArray(p.pendingApprovals)
            ? p.pendingApprovals.map((a: any) => mapApproval(a, this.activeAgent))
            : [];
          this.emitChat(false);
          break;
        case 'projects':
          this.workspaceFolders = Array.isArray(p.projects)
            ? p.projects.map((pr: any) => ({
                name: String(pr.name || pr.path || 'Project'),
                path: String(pr.path || ''),
                uri: pr.path ? `file://${pr.path}` : '',
              }))
            : [];
          break;
        case 'settings':
          if (p.settings && typeof p.settings === 'object') {
            this.settingsMap = p.settings;
            if (this.settingsOpen) this.emitSettingsPage(this.currentSettingsPage);
          }
          break;
        case 'toast':
          if (p.message) {
            this.emit({ type: 'toast', level: p.level || 'info', message: String(p.message) });
          }
          break;
      }
      return;
    }

    if (msg.type === 'ack' && msg.ok === false && msg.error) {
      this.emit({ type: 'toast', level: 'error', message: String(msg.error) });
    }
  }

  private emitAgents() {
    const labels: Record<AgentKind, string> = {
      AGY: 'Antigravity',
      CLAUDE: 'Claude Code',
      OPENCODE: 'OpenCode',
      CODEX: 'Codex',
    };
    const agents: AgentStatus[] = this.enabledAgents.map((kind) => ({
      kind,
      label: labels[kind] || kind,
      state: 'online',
      detail: 'Synced from phone',
    }));
    this.emit({ type: 'agents', agents });
  }

  private emitModels() {
    this.emit({
      type: 'models',
      state: {
        agent: this.activeAgent,
        models: this.availableModels,
        selectedModelId: this.selectedModelId,
        thinking: this.thinkingPreference,
      } as any,
    });
  }

  private emitChat(full: boolean) {
    const convId = this.currentConversation?.id || null;
    this.emit({
      type: 'chat',
      conversationId: convId,
      patch: {
        full,
        agent: this.activeAgent,
        conversation: this.currentConversation,
        messages: this.messages,
        isStreaming: this.isStreaming,
        isLoading: this.isLoading,
        error: this.conversationError,
        approvals: this.pendingApprovals,
        modelId: this.selectedModelId || null,
      } as any,
    });
  }

  private emitSettingsPage(pageId: string) {
    const entries = Object.entries(this.settingsMap);
    const items: SettingItem[] = entries.map(([key, val]) => {
      const label = key.replace(/[._]/g, ' ').replace(/\b\w/g, (c) => c.toUpperCase());
      if (typeof val === 'boolean') {
        return {
          kind: 'toggle',
          id: key,
          label,
          value: val,
        } as unknown as SettingItem;
      }
      return {
        kind: 'info',
        id: key,
        label,
        value: String(val ?? ''),
      } as unknown as SettingItem;
    });

    const page: SettingsPage = {
      id: pageId,
      title: pageId === 'root' ? 'Settings & Preferences' : pageId,
      sections: [
        {
          id: 'phone-settings',
          title: 'Phone Settings',
          items,
        } as any,
      ],
    };
    this.emit({ type: 'settings', page });
  }

  send(msg: ViewToHost) {
    switch (msg.type) {
      case 'ready':
        if (this.ws?.readyState === WebSocket.OPEN) {
          this.ws.send(JSON.stringify({ type: 'hello', lastSeq: this.lastSeq }));
        } else {
          this.connect();
        }
        break;
      case 'openConversation':
        if (msg.id) {
          this.sendCmd('select_conversation', { id: msg.id, ...(msg.agent ? { agent: msg.agent } : {}) });
        } else {
          this.sendCmd('new_chat', msg.agent ? { agent: msg.agent } : {});
        }
        break;
      case 'send':
        this.sendCmd('send_message', { content: msg.text });
        break;
      case 'stop':
        this.sendCmd('stop_streaming');
        break;
      case 'approval':
        if (msg.deny) {
          this.sendCmd('reject_tool', { id: msg.key, feedback: msg.feedback || '' });
        } else {
          this.sendCmd('approve_tool', { id: msg.key, choiceId: msg.choiceId || 'approve' });
        }
        break;
      case 'selectModel':
        this.sendCmd('select_model', { modelId: msg.modelId });
        break;
      case 'conversationAction':
        if (msg.action === 'delete') this.sendCmd('delete_conversation', { id: msg.id });
        else if (msg.action === 'fork') this.sendCmd('fork_conversation', { id: msg.id });
        else if (msg.action === 'rename' && msg.value) this.sendCmd('rename_conversation', { id: msg.id, title: msg.value });
        else if (msg.action === 'copyId') navigator.clipboard?.writeText(msg.id).catch(() => {});
        break;
      case 'setControl':
        if (msg.id === 'thinking') this.sendCmd('set_thinking_preference', { level: msg.value });
        break;
      case 'requestSettings':
        this.settingsOpen = true;
        this.currentSettingsPage = msg.page || 'root';
        this.emitSettingsPage(this.currentSettingsPage);
        break;
      case 'closeSettings':
        this.settingsOpen = false;
        break;
      case 'settingChange':
        this.sendCmd('update_setting', { key: msg.id, value: msg.value });
        this.emit({ type: 'settingDone', page: msg.page, id: msg.id, rowId: msg.rowId, ok: true });
        break;
      case 'setUiPref': {
        this.uiPrefs = { ...this.uiPrefs, [msg.key]: msg.value } as UiPrefs;
        saveUiPrefs(this.uiPrefs);
        this.emit({ type: 'uiPrefs', prefs: this.uiPrefs });
        break;
      }
      case 'requestNotes':
        this.sendCmd('notes_list');
        break;
      case 'notesAction':
        if (msg.action === 'delete' && msg.note?.id) {
          this.sendCmd('notes_delete', { id: msg.note.id });
        }
        break;
      case 'copy':
        navigator.clipboard?.writeText(msg.text).catch(() => {});
        break;
      case 'openUrl':
        window.open(msg.url, '_blank', 'noopener,noreferrer');
        break;
      case 'powerOff':
        fetch('/api/web-sync/auth/logout', {
          method: 'POST',
          headers: { 'X-WebSync-CSRF': this.csrfToken },
        }).finally(() => location.reload());
        break;
      default:
        break;
    }
  }
}

export const webSyncBridge = new WebSyncBridge();
