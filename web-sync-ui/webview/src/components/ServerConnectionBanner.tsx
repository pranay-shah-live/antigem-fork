// The browser's own link to the phone (Web Sync). Unlike ConnectionBanner (an agent being down), this shows when
// the gateway serving this page is gone: Web Sync switched off on the phone, or the AntiGem app killed.
import { Show } from 'solid-js';
import { state } from '../state/store';

export function ServerConnectionBanner() {
  const disconnected = () => state.connection === 'disconnected';
  const connecting = () => state.connection === 'connecting';
  return (
    <Show when={disconnected() || connecting()}>
      <div class="conn-banner" classList={{ connecting: connecting() }}>
        <span class="conn-lead">
          <Show when={connecting()} fallback={<span class="conn-dot" />}>
            <span class="conn-spinner" />
          </Show>
          <span class="conn-text">
            {connecting() ? 'Connecting to your phone…' : 'Disconnected from your phone'}
            <Show when={disconnected()}>
              <span class="conn-detail"> · reconnecting…</span>
            </Show>
          </span>
        </span>
      </div>
    </Show>
  );
}
