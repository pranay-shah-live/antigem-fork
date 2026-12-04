#!/usr/bin/env node
// Standalone mock server for testing app/src/main/assets/web-sync/ in a desktop browser
// without an Android device. Run: node docs/web-sync-mock-server.mjs
import http from 'node:http';
import fs from 'node:fs';
import path from 'node:path';
import crypto from 'node:crypto';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const ASSETS_DIR = path.resolve(__dirname, '../app/src/main/assets/web-sync');
const PORT = Number(process.env.PORT || 8443);

const pairSessions = new Map();
const sessions = new Map();
let seq = 1;

const state = {
  phoneName: 'Mock Pixel 9 Pro',
  activeAgent: 'AGY',
  newChatAgent: 'AGY',
  enabledAgents: ['AGY', 'CLAUDE', 'OPENCODE', 'CODEX', 'LOCAL'],
  conversations: [
    { id: 'c1', title: 'Web Sync Architecture', agent: 'AGY' },
    { id: 'c2', title: 'Fix Auth Token Refresh', agent: 'CLAUDE' },
  ],
  pinnedIds: ['c1'],
  currentConversation: { id: 'c1', title: 'Web Sync Architecture', agent: 'AGY' },
  messages: [
    { id: 'm1', role: 'USER', content: 'Summarize the Web Sync architecture.' },
    { id: 'm2', role: 'ASSISTANT', modelId: 'gemini-2.5-pro', content: 'Android stays the primary device; the desktop browser connects over a single-origin gateway.' },
  ],
  isStreaming: false,
  availableModels: [
    { id: 'gemini-2.5-pro', displayName: 'Gemini 2.5 Pro' },
    { id: 'claude-sonnet-4', displayName: 'Claude Sonnet 4' },
  ],
  selectedModelId: 'gemini-2.5-pro',
  thinkingPreference: 'DEFAULT',
  pendingApprovals: [],
  projects: [{ name: 'Antigem Fork', path: '/data/data/com.termux/files/home/antigem' }],
  activeProject: { name: 'Antigem Fork', path: '/data/data/com.termux/files/home/antigem' },
  openTabs: [{ path: 'README.md', name: 'README.md', isModified: false }],
  activeTabPath: 'README.md',
  settings: [
    { key: 'app_theme_mode', title: 'Theme Mode', description: 'Follow system or force Dark/Light', type: 'enum', options: ['SYSTEM', 'DARK', 'LIGHT'], value: 'DARK' },
    { key: 'working_animation_enabled', title: 'Working Animation', description: 'Show spinner while thinking', type: 'boolean', value: true },
  ],
};

function readBody(req) {
  return new Promise((resolve) => {
    const chunks = [];
    req.on('data', (c) => chunks.push(c));
    req.on('end', () => resolve(Buffer.concat(chunks).toString('utf8')));
  });
}

function sendJson(res, status, obj, headers = {}) {
  const body = JSON.stringify(obj);
  res.writeHead(status, { 'Content-Type': 'application/json', ...headers });
  res.end(body);
}

const server = http.createServer(async (req, res) => {
  const url = new URL(req.url, `http://${req.headers.host}`);
  if (req.method === 'GET' && url.pathname === '/api/web-sync/health') {
    return sendJson(res, 200, { status: 'ok', port: PORT });
  }
  if (req.method === 'POST' && url.pathname === '/api/web-sync/pair/init') {
    const id = crypto.randomUUID();
    const challenge = crypto.randomBytes(16).toString('hex');
    const code = String(Math.floor(100000 + Math.random() * 900000));
    pairSessions.set(id, { id, challenge, code, status: 'pending' });
    console.log(`[PAIR] New session ${id} | 6-digit code: ${code}`);
    return sendJson(res, 200, { pairSessionId: id, challenge, expiresInSec: 120 });
  }
  if (req.method === 'POST' && url.pathname === '/api/web-sync/pair/verify-code') {
    const body = JSON.parse((await readBody(req)) || '{}');
    const ps = pairSessions.get(body.pairSessionId);
    if (!ps || ps.code !== String(body.code || '').trim()) {
      return sendJson(res, 403, { error: 'Wrong pairing code' });
    }
    const token = crypto.randomBytes(24).toString('hex');
    const csrfToken = crypto.randomBytes(16).toString('hex');
    sessions.set(token, { sessionId: crypto.randomUUID(), csrfToken });
    return sendJson(res, 200, { sessionId: token, csrfToken, deviceName: 'Mock Browser' }, {
      'Set-Cookie': `ag_websync=${token}; HttpOnly; SameSite=Strict; Path=/`,
    });
  }
  if (req.method === 'GET' && url.pathname === '/api/web-sync/auth/me') {
    const cookie = (req.headers.cookie || '').split(';').map((s) => s.trim()).find((s) => s.startsWith('ag_websync='));
    const token = cookie ? cookie.split('=')[1] : '';
    const s = sessions.get(token);
    if (!s) return sendJson(res, 401, { error: 'Authentication required' });
    return sendJson(res, 200, { sessionId: s.sessionId, csrfToken: s.csrfToken });
  }
  if (req.method === 'GET' && url.pathname === '/api/web-sync/snapshot') {
    return sendJson(res, 200, { type: 'snapshot', seq: ++seq, ...state });
  }

  // Static assets
  const rel = url.pathname === '/' ? 'index.html' : url.pathname.replace(/^\/+/, '');
  const filePath = path.join(ASSETS_DIR, rel);
  if (filePath.startsWith(ASSETS_DIR) && fs.existsSync(filePath) && fs.statSync(filePath).isFile()) {
    const ext = path.extname(filePath);
    const mime = { '.html': 'text/html', '.js': 'application/javascript', '.css': 'text/css' }[ext] || 'application/octet-stream';
    res.writeHead(200, { 'Content-Type': mime });
    return fs.createReadStream(filePath).pipe(res);
  }
  res.writeHead(404);
  res.end('Not found');
});

server.listen(PORT, '127.0.0.1', () => {
  console.log(`AntiGem Web Sync Mock Server listening at http://127.0.0.1:${PORT}`);
});
