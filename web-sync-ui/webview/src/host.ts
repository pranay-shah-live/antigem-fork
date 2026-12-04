// The only bridge between the UI and the outside world.
// In VS Code: the webview postMessage channel. In a browser (AntiGem Web Sync): WebSyncBridge over /ws/web-sync.
import type { HostToView, ViewToHost } from '@shared/protocol';
import { webSyncBridge } from './webSyncBridge';

type Listener = (msg: HostToView) => void;

declare function acquireVsCodeApi(): {
  postMessage(msg: unknown): void;
  getState(): unknown;
  setState(state: unknown): void;
};

const listeners = new Set<Listener>();
const emit = (msg: HostToView) => listeners.forEach((l) => l(msg));

export const isVsCode = typeof (globalThis as any).acquireVsCodeApi === 'function';

let sendImpl: (msg: ViewToHost) => void;
let getStateImpl: () => unknown = () => undefined;
let setStateImpl: (s: unknown) => void = () => {};

if (isVsCode) {
  const api = acquireVsCodeApi();
  sendImpl = (m) => api.postMessage(m);
  getStateImpl = () => api.getState();
  setStateImpl = (s) => api.setState(s);
  window.addEventListener('message', (e) => {
    if (e.origin !== location.origin) return;
    emit(e.data as HostToView);
  });
} else {
  webSyncBridge.onMessage(emit);
  sendImpl = (m) => webSyncBridge.send(m);
  getStateImpl = () => {
    try {
      return JSON.parse(localStorage.getItem('antigem-view-state') ?? 'null');
    } catch {
      return undefined;
    }
  };
  setStateImpl = (s) => {
    try {
      localStorage.setItem('antigem-view-state', JSON.stringify(s));
    } catch {
      /* ignore */
    }
  };
}

export const host = {
  send: (msg: ViewToHost) => sendImpl(msg),
  onMessage: (l: Listener) => {
    listeners.add(l);
    return () => listeners.delete(l);
  },
  getState: <T>() => getStateImpl() as T | undefined,
  setState: (s: unknown) => setStateImpl(s),
};
