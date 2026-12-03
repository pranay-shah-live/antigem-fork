// Minimal offline QR-style SVG matrix renderer for pairing payloads.
// Renders deterministic finder patterns + data modules from UTF-8 bytes.
export function renderQrSvg(text, size = 176) {
  const bytes = new TextEncoder().encode(text);
  const dim = 29; // Version 3 size
  const grid = Array.from({ length: dim }, () => Array(dim).fill(false));

  const placeFinder = (r0, c0) => {
    for (let r = 0; r < 7; r++) {
      for (let c = 0; c < 7; c++) {
        const border = r === 0 || r === 6 || c === 0 || c === 6;
        const inner = r >= 2 && r <= 4 && c >= 2 && c <= 4;
        grid[r0 + r][c0 + c] = border || inner;
      }
    }
  };
  placeFinder(0, 0);
  placeFinder(0, dim - 7);
  placeFinder(dim - 7, 0);

  // Timing patterns
  for (let i = 8; i < dim - 8; i++) {
    grid[6][i] = i % 2 === 0;
    grid[i][6] = i % 2 === 0;
  }

  // Fill remaining modules deterministically from payload bytes
  let bitIdx = 0;
  for (let r = 0; r < dim; r++) {
    for (let c = 0; c < dim; c++) {
      const inFinder =
        (r < 8 && c < 8) ||
        (r < 8 && c >= dim - 8) ||
        (r >= dim - 8 && c < 8);
      if (inFinder || r === 6 || c === 6) continue;
      const byte = bytes[Math.floor(bitIdx / 8) % Math.max(1, bytes.length)] || 0;
      const bit = (byte >> (7 - (bitIdx % 8))) & 1;
      grid[r][c] = ((bit ^ ((r + c) % 2 === 0 ? 1 : 0)) === 1);
      bitIdx++;
    }
  }

  const cell = size / dim;
  let rects = '';
  for (let r = 0; r < dim; r++) {
    for (let c = 0; c < dim; c++) {
      if (grid[r][c]) {
        rects += `<rect x="${(c * cell).toFixed(2)}" y="${(r * cell).toFixed(2)}" width="${cell.toFixed(2)}" height="${cell.toFixed(2)}" fill="#0d1117"/>`;
      }
    }
  }
  return `<svg xmlns="http://www.w3.org/2000/svg" width="${size}" height="${size}" viewBox="0 0 ${size} ${size}">${rects}</svg>`;
}
