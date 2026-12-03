// Browser-side ChatWallpaper state (matches theme/ChatWallpaper.kt).
import { createSignal } from 'solid-js';

export type WallpaperMode = 'theme' | 'none' | 'picture';

const KEY_MODE = 'antigem_wallpaper_mode';
const KEY_FADE = 'antigem_wallpaper_fade';
const KEY_SOFTEN = 'antigem_wallpaper_soften';
const KEY_PIC = 'antigem_wallpaper_pic';

function loadMode(): WallpaperMode {
  const v = localStorage.getItem(KEY_MODE);
  return v === 'none' || v === 'picture' || v === 'theme' ? v : 'theme';
}

function loadFade(): number {
  const v = parseFloat(localStorage.getItem(KEY_FADE) ?? '0.55');
  return Number.isFinite(v) ? Math.min(1, Math.max(0, v)) : 0.55;
}

function loadSoften(): boolean {
  const v = localStorage.getItem(KEY_SOFTEN);
  return v === null ? true : v === 'true';
}

export const [wallpaperMode, setWallpaperModeSignal] = createSignal<WallpaperMode>(loadMode());
export const [wallpaperFade, setWallpaperFadeSignal] = createSignal<number>(loadFade());
export const [wallpaperSoften, setWallpaperSoftenSignal] = createSignal<boolean>(loadSoften());
export const [wallpaperPicture, setWallpaperPictureSignal] = createSignal<string | null>(localStorage.getItem(KEY_PIC));

export function setWallpaperMode(mode: WallpaperMode) {
  setWallpaperModeSignal(mode);
  try { localStorage.setItem(KEY_MODE, mode); } catch { /* ignore */ }
}

export function setWallpaperFade(fade: number) {
  const clamped = Math.min(1, Math.max(0, fade));
  setWallpaperFadeSignal(clamped);
  try { localStorage.setItem(KEY_FADE, String(clamped)); } catch { /* ignore */ }
}

export function setWallpaperSoften(soften: boolean) {
  setWallpaperSoftenSignal(soften);
  try { localStorage.setItem(KEY_SOFTEN, String(soften)); } catch { /* ignore */ }
}

export function clearWallpaperPicture() {
  setWallpaperPictureSignal(null);
  try { localStorage.removeItem(KEY_PIC); } catch { /* ignore */ }
  if (wallpaperMode() === 'picture') setWallpaperMode('theme');
}

/** Resize an uploaded image to at most 1280px and store as JPEG data URL in localStorage. */
export function setWallpaperFromFile(file: File): Promise<void> {
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onerror = () => reject(reader.error);
    reader.onload = () => {
      const img = new Image();
      img.onerror = () => reject(new Error('Invalid image'));
      img.onload = () => {
        const max = 1280;
        let { width, height } = img;
        if (width > max || height > max) {
          const scale = max / Math.max(width, height);
          width = Math.round(width * scale);
          height = Math.round(height * scale);
        }
        const canvas = document.createElement('canvas');
        canvas.width = width;
        canvas.height = height;
        const ctx = canvas.getContext('2d');
        if (!ctx) {
          reject(new Error('Canvas unavailable'));
          return;
        }
        ctx.drawImage(img, 0, 0, width, height);
        const dataUrl = canvas.toDataURL('image/jpeg', 0.85);
        try {
          localStorage.setItem(KEY_PIC, dataUrl);
          setWallpaperPictureSignal(dataUrl);
          setWallpaperMode('picture');
          resolve();
        } catch (e) {
          reject(e);
        }
      };
      img.src = String(reader.result);
    };
    reader.readAsDataURL(file);
  });
}
