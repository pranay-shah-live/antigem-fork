// ui/settings/ChatWallpaperCard.kt + theme/ChatWallpaper.kt
import { Show } from 'solid-js';
import {
  clearWallpaperPicture,
  setWallpaperFade,
  setWallpaperFromFile,
  setWallpaperMode,
  setWallpaperSoften,
  wallpaperFade,
  wallpaperMode,
  wallpaperPicture,
  wallpaperSoften,
  type WallpaperMode,
} from '../state/wallpaper';
import { Icon } from '../ui/primitives';

export function WallpaperLayer() {
  return (
    <Show when={wallpaperMode() === 'picture' && wallpaperPicture()}>
      {(pic) => (
        <div
          class="wallpaper-layer"
          style={{
            position: 'absolute',
            inset: '0',
            'pointer-events': 'none',
            overflow: 'hidden',
            'z-index': '0',
          }}
        >
          <img
            src={pic()}
            alt=""
            style={{
              width: '100%',
              height: '100%',
              'object-fit': 'cover',
              filter: wallpaperSoften() ? 'blur(16px) scale(1.06)' : 'none',
              transition: 'filter 200ms ease',
            }}
          />
          <div
            style={{
              position: 'absolute',
              inset: '0',
              background: 'var(--bg)',
              opacity: wallpaperFade(),
            }}
          />
        </div>
      )}
    </Show>
  );
}

export function ChatWallpaperCard() {
  let fileInput: HTMLInputElement | undefined;
  const modes: { id: WallpaperMode; label: string }[] = [
    { id: 'theme', label: 'Theme' },
    { id: 'none', label: 'None' },
    { id: 'picture', label: 'Picture' },
  ];

  const onFile = async (e: Event) => {
    const file = (e.target as HTMLInputElement).files?.[0];
    if (!file) return;
    try {
      await setWallpaperFromFile(file);
    } catch {
      /* ignore */
    }
    if (fileInput) fileInput.value = '';
  };

  return (
    <div class="settings-card" style={{ padding: '12px 14px', 'margin-top': '10px', 'border-radius': '12px', border: '1px solid var(--border)' }}>
      <div style={{ display: 'flex', 'align-items': 'center', 'justify-content': 'space-between', 'margin-bottom': '10px' }}>
        <div style={{ display: 'flex', 'align-items': 'center', gap: '8px' }}>
          <Icon name="image" size={18} />
          <span style={{ 'font-weight': '600', 'font-size': '13px' }}>Chat Wallpaper</span>
        </div>
        <Show when={wallpaperPicture()}>
          <button class="text-btn" style={{ 'font-size': '12px' }} onClick={clearWallpaperPicture}>
            Remove
          </button>
        </Show>
      </div>

      <div style={{ display: 'flex', gap: '6px', 'margin-bottom': '10px' }}>
        {modes.map((m) => (
          <button
            class="seg-btn"
            classList={{ active: wallpaperMode() === m.id }}
            style={{
              flex: '1',
              padding: '6px 8px',
              'border-radius': '8px',
              border: '1px solid var(--border)',
              background: wallpaperMode() === m.id ? 'var(--primary)' : 'transparent',
              color: wallpaperMode() === m.id ? 'var(--on-primary, #fff)' : 'inherit',
              'font-size': '12px',
              cursor: 'pointer',
            }}
            onClick={() => {
              if (m.id === 'picture' && !wallpaperPicture()) fileInput?.click();
              else setWallpaperMode(m.id);
            }}
          >
            {m.label}
          </button>
        ))}
      </div>

      <input ref={fileInput} type="file" accept="image/*" style={{ display: 'none' }} onChange={onFile} />

      <div style={{ display: 'flex', 'align-items': 'center', gap: '10px', 'margin-bottom': '8px' }}>
        <button
          class="seg-btn"
          style={{
            padding: '5px 10px',
            'border-radius': '8px',
            border: '1px solid var(--border)',
            background: 'transparent',
            color: 'inherit',
            'font-size': '12px',
            cursor: 'pointer',
          }}
          onClick={() => fileInput?.click()}
        >
          Choose Picture
        </button>
        <label style={{ display: 'flex', 'align-items': 'center', gap: '6px', 'font-size': '12px', cursor: 'pointer' }}>
          <input type="checkbox" checked={wallpaperSoften()} onChange={(e) => setWallpaperSoften(e.currentTarget.checked)} />
          Soften
        </label>
      </div>

      <div style={{ display: 'flex', 'align-items': 'center', gap: '8px', 'font-size': '12px' }}>
        <span style={{ 'min-width': '34px' }}>Fade</span>
        <input
          type="range"
          min="0"
          max="1"
          step="0.05"
          value={wallpaperFade()}
          onInput={(e) => setWallpaperFade(parseFloat(e.currentTarget.value))}
          style={{ flex: '1' }}
        />
        <span style={{ 'min-width': '34px', 'text-align': 'right' }}>{Math.round(wallpaperFade() * 100)}%</span>
      </div>
    </div>
  );
}
