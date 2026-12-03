// ui/chat/PromptNavigator.kt: jump between user prompts in a long chat.
import { createMemo, createSignal, For, Show } from 'solid-js';
import { messages, state } from '../state/store';
import { Icon } from '../ui/primitives';

export const [promptNavOpen, setPromptNavOpen] = createSignal(false);

export interface PromptEntry {
  id: string;
  index: number;
  text: string;
}

export function useUserPrompts() {
  return createMemo<PromptEntry[]>(() => {
    const out: PromptEntry[] = [];
    let idx = 1;
    for (const id of state.chat.order) {
      const m = messages[id];
      if (m && m.role === 'USER' && m.content.trim()) {
        out.push({ id, index: idx++, text: m.content.trim() });
      }
    }
    return out;
  });
}

export function jumpToPrompt(id: string) {
  setPromptNavOpen(false);
  requestAnimationFrame(() => {
    const el = document.querySelector<HTMLElement>(`[data-msg-id="${CSS.escape(id)}"]`);
    if (el) {
      el.scrollIntoView({ behavior: 'smooth', block: 'start' });
    }
  });
}

export function PromptNavigatorSheet() {
  const prompts = useUserPrompts();

  return (
    <Show when={promptNavOpen()}>
      <div class="sheet-backdrop" onClick={() => setPromptNavOpen(false)}>
        <div class="sheet" role="dialog" aria-label="Prompt Navigator" onClick={(e) => e.stopPropagation()}>
          <div class="sheet-handle" />
          <div class="sheet-head">
            <div class="sheet-head-left">
              <Icon name="checklist" size={18} />
              <span class="sheet-title">Prompts ({prompts().length})</span>
            </div>
            <button class="icon-btn" title="Close" onClick={() => setPromptNavOpen(false)}>
              <Icon name="close" size={18} />
            </button>
          </div>
          <div class="sheet-body" style={{ 'max-height': '55vh', overflow: 'auto', padding: '4px 12px 16px' }}>
            <Show when={prompts().length > 0} fallback={<div class="empty-hint">No prompts in this chat yet.</div>}>
              <For each={prompts()}>
                {(p) => (
                  <button
                    class="prompt-nav-item"
                    onClick={() => jumpToPrompt(p.id)}
                    style={{
                      display: 'flex',
                      'align-items': 'flex-start',
                      gap: '10px',
                      width: '100%',
                      'text-align': 'left',
                      padding: '10px 12px',
                      'border-radius': '10px',
                      background: 'transparent',
                      border: 'none',
                      color: 'inherit',
                      cursor: 'pointer',
                    }}
                  >
                    <span
                      style={{
                        'min-width': '22px',
                        height: '22px',
                        'border-radius': '999px',
                        background: 'var(--surface-variant, rgba(128,128,128,0.16))',
                        display: 'inline-flex',
                        'align-items': 'center',
                        'justify-content': 'center',
                        'font-size': '11px',
                        'font-weight': '600',
                        'flex-shrink': '0',
                      }}
                    >
                      {p.index}
                    </span>
                    <span
                      style={{
                        'font-size': '13px',
                        'line-height': '1.35',
                        overflow: 'hidden',
                        display: '-webkit-box',
                        '-webkit-line-clamp': '2',
                        '-webkit-box-orient': 'vertical',
                      }}
                    >
                      {p.text}
                    </span>
                  </button>
                )}
              </For>
            </Show>
          </div>
        </div>
      </div>
    </Show>
  );
}
