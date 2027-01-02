export function normalizeCode(text: string) {
  return text.trim().replace(/[a-z]/g, (letter) => letter.toUpperCase());
}
export const validCode = (text: string) => /^[A-Z]{5}$/.test(text);
export function invitation(code: string) {
  return new URL('/join#' + code, window.location.origin).href;
}

export function remainingSeconds(
  expiresAt: string,
  serverTime: string,
  elapsedMs: number,
) {
  return Math.max(
    0,
    Math.ceil(
      (Date.parse(expiresAt) - Date.parse(serverTime) - elapsedMs) / 1000,
    ),
  );
}
export function countdown(seconds: number) {
  return [
    Math.floor(seconds / 3600),
    Math.floor(seconds / 60) % 60,
    seconds % 60,
  ]
    .map((n) => String(n).padStart(2, '0'))
    .join(':');
}
export function megabytes(bytes: number) {
  return (bytes / 1_000_000).toLocaleString(undefined, {
    maximumFractionDigits: 6,
  });
}
