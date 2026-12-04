// Bridge between AntiGem Web Sync Gateway (/ws/web-sync + /api/web-sync/*)
// and the SolidJS UI's HostToView / ViewToHost protocol.
import type { AgentKind, AiModel, ChatMessage, Conversation } from '@shared/model';
import type {
  AgentStatus,
  ApprovalView,
  ControlChipView,
  NoteView,
  HostToView,
  SettingsPage,
  SettingItem,
  UiPrefs,
  ViewToHost,
  WorkspaceFolder,
  QuestionView,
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

function mapQuestion(item: any, agent: AgentKind): QuestionView | null {
  const tc = item?.toolCall;
  if (tc?.toolType !== 'ASK_CHOICE' || !tc.questionnaire) return null;
  return { key: String(tc.id || item?.messageId || ''), agent, questionnaire: tc.questionnaire };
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
  private pendingQuestion: QuestionView | null = null;
  private queued: any[] = [];
  private workspaceFolders: WorkspaceFolder[] = [];
  private settingDescriptors: any[] = [];
  private emittedConversationId: string | null | undefined;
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
      this.activeAgent = toAgentKind(msg.currentConversation?.agent || msg.activeAgent || msg.newChatAgent);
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
        ? this.mapPending(msg.pendingApprovals)
        : [];
      this.queued = Array.isArray(msg.queuedMessages) ? msg.queuedMessages : [];
      this.workspaceFolders = Array.isArray(msg.projects)
        ? msg.projects.map((p: any) => ({
            name: String(p.name || p.path || 'Project'),
            path: String(p.path || ''),
            uri: p.path ? `file://${p.path}` : '',
          }))
        : [];
      if (Array.isArray(msg.settings)) this.settingDescriptors = msg.settings;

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
      if (Array.isArray(msg.notes)) this.emit({ type: 'notes', notes: msg.notes as NoteView[] });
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
          this.emitModels();
          this.emitChat();
          break;
        case 'messages':
          this.messages = Array.isArray(p.messages) ? p.messages : [];
          this.emitChat();
          break;
        case 'streaming':
          this.isStreaming = Boolean(p.isStreaming);
          this.emitChat(false);
          break;
        case 'load_state':
          this.isLoading = Boolean(p.isLoadingConversation);
          this.conversationError = p.conversationError || null;
          this.emitChat();
          break;
        case 'thinking':
          this.thinkingPreference = String(p.thinkingPreference || 'MEDIUM');
          this.emitChat();
          break;
        case 'approvals':
          this.pendingApprovals = Array.isArray(p.pendingApprovals)
            ? this.mapPending(p.pendingApprovals)
            : [];
          this.emitChat(false);
          break;
        case 'queued':
          this.queued = Array.isArray(p.queuedMessages) ? p.queuedMessages : [];
          this.emitChat();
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
        case 'model_state':
          this.activeAgent = toAgentKind(p.agent);
          this.availableModels = Array.isArray(p.models) ? p.models : [];
          this.selectedModelId = String(p.selectedModelId || '');
          this.emitModels();
          break;
        case 'settings':
          if (Array.isArray(p.settings)) {
            this.settingDescriptors = p.settings;
            if (this.settingsOpen) this.emitSettingsPage(this.currentSettingsPage);
          }
          break;
        case 'notes':
          if (Array.isArray(p.notes)) this.emit({ type: 'notes', notes: p.notes as NoteView[] });
          break;
        case 'toast':
          if (p.message) {
            this.emit({ type: 'toast', level: p.level || 'info', message: String(p.message) });
          }
          break;
        case 'agents':
          if (Array.isArray(p.agents)) {
            this.emit({ type: 'agents', agents: p.agents as AgentStatus[] });
          }
          break;
        case 'checkpoints':
          this.emit({
            type: 'checkpoints',
            conversationId: String(p.conversationId || ''),
            project: p.project ?? null,
            byMessage: p.byMessage || {},
          });
          break;
        case 'jarvis':
          this.emit({ type: 'jarvis', state: p.state || p, full: Boolean(p.full) });
          break;
        case 'automations':
          if (Array.isArray(p.automations)) {
            this.emit({ type: 'automationsState', automations: p.automations });
          }
          break;
        case 'memory':
          this.emit({
            type: 'memoryResult',
            reqId: String(p.reqId || ''),
            applied: p.applied ?? null,
            enabled: Boolean(p.enabled),
            error: p.error ?? null,
          });
          break;
      }
      return;
    }

    if (msg.type === 'ack') {
      if (msg.ok === false && msg.error) this.emit({ type: 'toast', level: 'error', message: String(msg.error) });
      if (Array.isArray(msg.data?.notes)) this.emit({ type: 'notes', notes: msg.data.notes as NoteView[] });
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

  private mapPending(items: any[]): ApprovalView[] {
    this.pendingQuestion = items.map((item) => mapQuestion(item, this.activeAgent)).find((question) => question !== null) || null;
    return items
      .filter((item) => item?.toolCall?.toolType !== 'ASK_CHOICE')
      .map((item) => mapApproval(item, this.activeAgent));
  }

  private emitModels() {
    this.emit({
      type: 'models',
      state: {
        agent: this.activeAgent,
        models: this.availableModels,
        selectedId: this.selectedModelId || null,
      } as any,
    });
  }

  private emitChat(forceReset = false) {
    const convId = this.currentConversation?.id || null;
    const reset = forceReset || this.emittedConversationId !== convId;
    this.emittedConversationId = convId;
    const controls: ControlChipView[] = [
      {
        id: 'thinking',
        label: `Thinking · ${this.thinkingPreference}`,
        title: 'Thinking level',
        kind: 'select',
        value: this.thinkingPreference,
        icon: 'psychology',
        options: ['OFF', 'LOW', 'MEDIUM', 'HIGH', 'CUSTOM'].map((value) => ({ value, label: value[0] + value.slice(1).toLowerCase() })),
      },
    ];
    const sandboxDesc = this.settingDescriptors.find((d) => d?.key === 'command_sandbox_enabled');
    if (sandboxDesc) {
      const on = Boolean(sandboxDesc.value);
      controls.push({
        id: 'sandbox',
        label: on ? 'Sandbox · On' : 'Sandbox · Off',
        title: 'Command Sandbox',
        kind: 'toggle',
        value: on ? 'on' : 'off',
        icon: 'shield',
        tone: on ? 'success' : 'warn',
      });
    }
    const autoExecDesc = this.settingDescriptors.find((d) => d?.key === 'command_auto_execution_policy');
    if (autoExecDesc && Array.isArray(autoExecDesc.options)) {
      const val = String(autoExecDesc.value ?? '');
      controls.push({
        id: 'auto_exec',
        label: `Exec · ${val}`,
        title: 'Command Auto-Execution',
        kind: 'select',
        value: val,
        icon: 'bolt',
        options: autoExecDesc.options.map((opt: unknown) => ({ value: String(opt), label: String(opt) })),
      });
    }
    this.emit({
      type: 'chat',
      conversationId: convId,
      patch: {
        ...(reset ? { reset: true } : {}),
        agent: this.activeAgent,
        conversation: this.currentConversation,
        order: this.messages.map((message) => message.id),
        upserts: this.messages,
        isStreaming: this.isStreaming,
        isLoading: this.isLoading,
        error: this.conversationError,
        approvals: this.pendingApprovals,
        question: this.pendingQuestion,
        queued: this.queued,
        controls,
        modelId: this.selectedModelId || null,
      } as any,
    });
  }

  private categoryIcon(category: string): string {
    const c = category.toLowerCase();
    if (c.includes('appearance')) return 'palette';
    if (c.includes('chat')) return 'chat';
    if (c.includes('command') || c.includes('permission')) return 'shield';
    if (c.includes('tool') || c.includes('mcp')) return 'build';
    if (c.includes('developer')) return 'code';
    if (c.includes('ai') || c.includes('context')) return 'psychology';
    if (c.includes('agent') || c.includes('model')) return 'smart_toy';
    if (c.includes('environment') || c.includes('device')) return 'devices';
    if (c.includes('data') || c.includes('update')) return 'update';
    return 'tune';
  }

  private mapDescriptor(descriptor: any): SettingItem {
    const id = String(descriptor?.key || '');
    const label = String(descriptor?.title || id);
    const description = String(descriptor?.description || '');
    const value = descriptor?.value;
    if (descriptor?.type === 'boolean') {
      return { kind: 'toggle', id, label, description, value: Boolean(value) };
    }
    if (descriptor?.type === 'enum') {
      const options = Array.isArray(descriptor.options)
        ? descriptor.options.map((option: unknown) => ({ value: String(option), label: String(option) }))
        : [];
      return { kind: 'select', id, label, description, value: String(value ?? ''), options };
    }
    const rangeHint =
      descriptor?.type === 'number' && (descriptor?.min != null || descriptor?.max != null)
        ? `${description}${description ? ' ' : ''}(${descriptor.min ?? ''}–${descriptor.max ?? ''})`
        : description;
    return { kind: 'text', id, label, description: rangeHint, value: String(value ?? '') };
  }

  private emitSettingsPage(pageId: string) {
    const byCategory = new Map<string, SettingItem[]>();
    for (const descriptor of this.settingDescriptors) {
      const id = String(descriptor?.key || '');
      if (!id) continue;
      const category = String(descriptor.category || 'Phone Settings');
      const list = byCategory.get(category) || [];
      list.push(this.mapDescriptor(descriptor));
      byCategory.set(category, list);
    }

    if (pageId === 'root') {
      const categoryItems: SettingItem[] = Array.from(byCategory.entries()).map(([category, items]) => ({
        kind: 'page',
        id: `cat:${category}`,
        label: category,
        description: `${items.length} setting${items.length === 1 ? '' : 's'}`,
        icon: this.categoryIcon(category),
        badge: String(items.length),
      }));

      const page: SettingsPage = {
        id: 'root',
        title: 'Settings & Preferences',
        sections: [
          {
            id: 'categories',
            title: 'Phone Settings',
            items: categoryItems,
          },
          {
            id: 'web-appearance',
            title: 'Web UI',
            items: [
              { kind: 'page', id: 'local:themes', label: 'Themes', description: 'Color theme & palette', icon: 'palette' },
              { kind: 'page', id: 'local:appearance', label: 'Display & Layout', description: 'Font scale, grouping, message stats', icon: 'tune' },
            ],
          },
        ],
      };
      this.emit({ type: 'settings', page });
      return;
    }

    const targetCategory = pageId.startsWith('cat:') ? pageId.slice(4) : pageId;
    const items = byCategory.get(targetCategory) || [];
    const page: SettingsPage = {
      id: pageId,
      title: targetCategory,
      sections: [
        {
          id: targetCategory.toLowerCase().replace(/[^a-z0-9]+/g, '-'),
          title: targetCategory,
          items,
        },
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
        if (Array.isArray(msg.attachments) && msg.attachments.length > 0) {
          for (const att of msg.attachments) {
            this.sendCmd('add_attachment', att as unknown as Record<string, unknown>);
          }
        }
        this.sendCmd('send_message', { content: msg.text });
        break;
      case 'stop':
        this.sendCmd('stop_streaming');
        break;
      case 'queueAction':
        this.sendCmd(msg.action === 'sendNow' ? 'send_queued_now' : 'delete_queued', { id: msg.id });
        break;
      case 'answer':
        this.sendCmd('answer_question', {
          toolId: msg.key,
          answers: msg.answers,
          custom: msg.custom || {},
          skip: Boolean(msg.skip),
          cancel: Boolean(msg.cancel),
        });
        break;
      case 'approval':
        if (msg.deny) {
          this.sendCmd('reject_tool', { toolId: msg.key, reason: msg.feedback || '' });
        } else {
          this.sendCmd('approve_tool', { toolId: msg.key });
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
        if (msg.id === 'thinking') {
          this.sendCmd('set_thinking_preference', { preference: msg.value });
        } else {
          this.sendCmd('set_control', { id: msg.id, value: msg.value });
        }
        break;
      case 'retryConnections':
        this.connect();
        break;
      case 'checkpoint':
        this.sendCmd('checkpoint_action', { reqId: msg.reqId, request: msg.request });
        break;
      case 'memoryRequest':
        this.sendCmd('memory_request', { reqId: msg.reqId, op: msg.op, body: msg.body });
        break;
      case 'automationsWatch':
        this.sendCmd('automations_watch', { open: msg.open });
        break;
      case 'automationAction':
        this.sendCmd('automation_action', { action: msg.action, id: msg.id ?? null, data: msg.data ?? null });
        break;
      case 'jarvisAction':
        this.sendCmd('jarvis_action', msg as unknown as Record<string, unknown>);
        break;
      case 'requestSettings':
        this.settingsOpen = true;
        this.currentSettingsPage = msg.page || 'root';
        this.emitSettingsPage(this.currentSettingsPage);
        break;
      case 'closeSettings':
        this.settingsOpen = false;
        break;
      case 'settingChange': {
        const desc = this.settingDescriptors.find((d) => d?.key === msg.id);
        let value: unknown = msg.value;
        if (desc?.type === 'number') {
          const parsed = Number(msg.value);
          if (!Number.isFinite(parsed)) {
            this.emit({ type: 'settingDone', page: msg.page, id: msg.id, rowId: msg.rowId, ok: false, error: 'Invalid number' });
            break;
          }
          value = parsed;
        }
        this.sendCmd('update_setting', { key: msg.id, value });
        this.emit({ type: 'settingDone', page: msg.page, id: msg.id, rowId: msg.rowId, ok: true });
        break;
      }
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
        this.sendCmd('notes_action', { action: msg.action, note: msg.note });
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
