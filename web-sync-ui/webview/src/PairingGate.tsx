import { createSignal, onCleanup, onMount, Show } from 'solid-js';
import { App } from './App';
import { isVsCode } from './host';
import { renderQrSvg } from './qr';
import { startHost } from './state/store';
import { webSyncBridge } from './webSyncBridge';

export function PairingGate() {
  const [paired, setPaired] = createSignal(false);
  const [checking, setChecking] = createSignal(true);
  const [qrSvg, setQrSvg] = createSignal('');
  const [qrPayload, setQrPayload] = createSignal('');
  const [pairSessionId, setPairSessionId] = createSignal('');
  const [code, setCode] = createSignal('');
  const [status, setStatus] = createSignal('Waiting for phone approval…');
  const [error, setError] = createSignal('');
  let pairWs: WebSocket | null = null;
  let pollTimer: number | null = null;

  const cleanupPairing = () => {
    if (pairWs) {
      pairWs.close();
      pairWs = null;
    }
    if (pollTimer) {
      clearInterval(pollTimer);
      pollTimer = null;
    }
  };

  onCleanup(cleanupPairing);

  const finishPairing = (csrfToken: string) => {
    cleanupPairing();
    webSyncBridge.setCsrfToken(csrfToken || '');
    setPaired(true);
    setChecking(false);
    webSyncBridge.connect();
    startHost();
  };

  const claimPair = async (id: string, claimToken: string) => {
    const res = await fetch('/api/web-sync/pair/claim', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ pairSessionId: id, claimToken }),
    });
    if (!res.ok) throw new Error(`Claim failed (${res.status})`);
    const data = await res.json();
    finishPairing(data.csrfToken || '');
  };

  const startPairing = async () => {
    cleanupPairing();
    setError('');
    setStatus('Waiting for phone approval…');
    try {
      const res = await fetch('/api/web-sync/pair/init', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          deviceName: navigator.platform || 'Desktop Browser',
          browser: navigator.userAgent.includes('Edg/') ? 'Edge' : navigator.userAgent.includes('Firefox/') ? 'Firefox' : 'Chrome',
          os: navigator.platform || 'Desktop',
        }),
      });
      if (!res.ok) throw new Error(`Init failed (${res.status})`);
      const data = await res.json();
      setPairSessionId(data.pairSessionId);
      const payload = JSON.stringify({ v: 1, id: data.pairSessionId, challenge: data.challenge });
      setQrPayload(payload);
      setQrSvg(await renderQrSvg(payload, 180));

      const proto = location.protocol === 'https:' ? 'wss:' : 'ws:';
      pairWs = new WebSocket(`${proto}//${location.host}/ws/web-sync-pair?id=${encodeURIComponent(data.pairSessionId)}`);
      pairWs.onmessage = async (ev) => {
        try {
          const msg = JSON.parse(String(ev.data));
          if (msg.status === 'approved' && msg.claimToken) {
            await claimPair(data.pairSessionId, msg.claimToken);
          } else if (msg.status === 'expired') {
            setStatus('QR expired. Click "Generate New QR / Code".');
          }
        } catch (e: any) {
          setError(e?.message || 'Pairing failed');
        }
      };

      pollTimer = window.setInterval(async () => {
        try {
          const r = await fetch(`/api/web-sync/pair/status?id=${encodeURIComponent(data.pairSessionId)}`);
          if (!r.ok) return;
          const s = await r.json();
          if (s.status === 'approved' && s.claimToken) {
            await claimPair(data.pairSessionId, s.claimToken);
          }
        } catch {
          /* ignore */
        }
      }, 2000);
    } catch (e: any) {
      setError(e?.message || 'Unable to reach phone');
    }
  };

  const submitCode = async (e: Event) => {
    e.preventDefault();
    setError('');
    try {
      const res = await fetch('/api/web-sync/pair/verify-code', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ pairSessionId: pairSessionId(), code: code().trim() }),
      });
      if (!res.ok) {
        const body = await res.json().catch(() => ({}));
        throw new Error(body.error || `Invalid code (${res.status})`);
      }
      const data = await res.json();
      finishPairing(data.csrfToken || '');
    } catch (e: any) {
      setError(e?.message || 'Verification failed');
    }
  };

  onMount(async () => {
    if (isVsCode || window.location.search.includes('mock')) {
      setPaired(true);
      setChecking(false);
      startHost();
      return;
    }
    try {
      const res = await fetch('/api/web-sync/auth/me');
      if (res.ok) {
        const data = await res.json();
        finishPairing(data.csrfToken || '');
        return;
      }
    } catch {
      /* not paired */
    }
    setChecking(false);
    startPairing();
  });

  return (
    <Show
      when={paired()}
      fallback={
        <Show when={!checking()}>
          <div
            style={{
              height: '100%',
              display: 'grid',
              'place-items': 'center',
              padding: '24px',
              background: 'var(--bg, #181816)',
              color: 'var(--fg, #f5f5f4)',
              'font-family': 'system-ui, -apple-system, Segoe UI, Roboto, sans-serif',
            }}
          >
            <div
              style={{
                width: '100%',
                'max-width': '680px',
                background: 'var(--card, #232320)',
                border: '1px solid var(--border, #34332f)',
                'border-radius': '16px',
                padding: '24px',
              }}
            >
              <div style={{ display: 'flex', 'align-items': 'center', gap: '12px', 'margin-bottom': '18px' }}>
                <div
                  style={{
                    width: '12px',
                    height: '12px',
                    'border-radius': '50%',
                    background: 'var(--accent, #d97706)',
                    'box-shadow': '0 0 12px var(--accent, #d97706)',
                  }}
                />
                <div>
                  <h1 style={{ margin: 0, 'font-size': '18px' }}>AntiGem Web Sync</h1>
                  <p style={{ margin: '2px 0 0', 'font-size': '13px', opacity: 0.7 }}>
                    Pair this browser with your Android phone to sync chats, agents, and settings.
                  </p>
                </div>
              </div>

              <div style={{ display: 'grid', 'grid-template-columns': 'repeat(auto-fit, minmax(240px, 1fr))', gap: '18px' }}>
                <div
                  style={{
                    background: 'var(--bg, #181816)',
                    border: '1px solid var(--border, #34332f)',
                    'border-radius': '12px',
                    padding: '16px',
                    display: 'flex',
                    'flex-direction': 'column',
                    'align-items': 'center',
                    gap: '10px',
                    'text-align': 'center',
                  }}
                >
                  <div
                    style={{
                      width: '196px',
                      height: '196px',
                      background: '#fff',
                      padding: '8px',
                      'border-radius': '10px',
                      display: 'grid',
                      'place-items': 'center',
                    }}
                    innerHTML={qrSvg()}
                  />
                  <div style={{ 'font-size': '12px', opacity: 0.75 }}>
                    Open <strong>AntiGem → Settings → Web Sync</strong> on your phone to scan or approve.
                  </div>
                  <button
                    type="button"
                    onClick={() => navigator.clipboard?.writeText(qrPayload()).catch(() => {})}
                    style={{
                      background: 'var(--card, #232320)',
                      color: 'inherit',
                      border: '1px solid var(--border, #34332f)',
                      padding: '6px 12px',
                      'border-radius': '8px',
                      cursor: 'pointer',
                      'font-size': '12px',
                    }}
                  >
                    Copy QR Payload
                  </button>
                </div>

                <div
                  style={{
                    background: 'var(--bg, #181816)',
                    border: '1px solid var(--border, #34332f)',
                    'border-radius': '12px',
                    padding: '16px',
                    display: 'flex',
                    'flex-direction': 'column',
                    'justify-content': 'center',
                    gap: '12px',
                  }}
                >
                  <div style={{ 'font-weight': 600, 'font-size': '14px' }}>Or link with 6-digit code</div>
                  <div style={{ 'font-size': '12px', opacity: 0.75 }}>
                    Check <strong>Pending Pairing Requests</strong> on your phone for the 6-digit code.
                  </div>
                  <form onSubmit={submitCode} style={{ display: 'flex', gap: '8px' }}>
                    <input
                      type="text"
                      inputMode="numeric"
                      maxLength={6}
                      placeholder="6-digit code"
                      value={code()}
                      onInput={(e) => setCode(e.currentTarget.value)}
                      style={{
                        flex: 1,
                        background: 'var(--card, #232320)',
                        color: 'inherit',
                        border: '1px solid var(--border, #34332f)',
                        'border-radius': '8px',
                        padding: '8px 10px',
                        'font-size': '14px',
                      }}
                    />
                    <button
                      type="submit"
                      style={{
                        background: 'var(--accent, #d97706)',
                        color: '#fff',
                        border: 'none',
                        'border-radius': '8px',
                        padding: '8px 14px',
                        'font-weight': 600,
                        cursor: 'pointer',
                      }}
                    >
                      Link
                    </button>
                  </form>
                  <div style={{ 'font-size': '12px', color: error() ? '#ef4444' : 'inherit', opacity: error() ? 1 : 0.7 }}>
                    {error() || status()}
                  </div>
                  <button
                    type="button"
                    onClick={startPairing}
                    style={{
                      background: 'transparent',
                      color: 'inherit',
                      border: '1px solid var(--border, #34332f)',
                      padding: '6px 10px',
                      'border-radius': '8px',
                      cursor: 'pointer',
                      'font-size': '12px',
                    }}
                  >
                    Generate New QR / Code
                  </button>
                </div>
              </div>
            </div>
          </div>
        </Show>
      }
    >
      <App />
    </Show>
  );
}
