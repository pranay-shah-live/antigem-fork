// Entry point. In dev mode (?mock), dev/mock.ts simulates the host for browser previews.
if (import.meta.env.DEV) {
  await import('./dev/vscodeEmulation');
  await import('./dev/installMock');
}
import './vscodeReset';
import './state/jarvis';
import './state/groups';
import { render } from 'solid-js/web';
import { PairingGate } from './PairingGate';
import { initTheme } from './theme';
import 'katex/dist/katex.min.css';
import './styles/theme.css';
import './styles/base.css';
import './styles/chat.css';
import './styles/markdown.css';
import './styles/input.css';
import './styles/drawer.css';
import './styles/panels.css';
import './styles/settings.css';
import './styles/media.css';
import './styles/modelpicker.css';
import './styles/context.css';
import './styles/accounts.css';
import './styles/agentsetup.css';
import './styles/notes.css';
import './styles/jarvis.css';
import './styles/jarvispanel.css';
import './styles/groups.css';
import './styles/crew.css';

initTheme();
let root = document.getElementById('root');
if (!root) {
  root = document.createElement('div');
  root.id = 'root';
  document.body.appendChild(root);
}
render(() => <PairingGate />, root);

// the launch splash (index.html) fades once the UI has painted, after the crown has lifted into place
const splash = document.getElementById('splash');
if (splash) {
  const hide = () => {
    splash.classList.add('gone');
    setTimeout(() => splash.remove(), 300);
  };
  requestAnimationFrame(() => requestAnimationFrame(() => setTimeout(hide, Math.max(0, 480 - performance.now()))));
}
