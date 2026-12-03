import QRCode from 'qrcode';

/** Render pairing data as a standards-compliant QR code. */
export function renderQrSvg(text: string, size = 176): Promise<string> {
  return QRCode.toString(text, {
    type: 'svg',
    width: size,
    margin: 4,
    errorCorrectionLevel: 'M',
    color: { dark: '#0d1117', light: '#ffffff' },
  });
}
