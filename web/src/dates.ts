/** Format a local Date object as YYYY-MM-DD. */
export function formatDateISO(date: Date): string {
  const y = date.getFullYear();
  const m = String(date.getMonth() + 1).padStart(2, '0');
  const d = String(date.getDate()).padStart(2, '0');
  return `${y}-${m}-${d}`;
}

export function todayISO(now: Date = new Date()): string {
  return formatDateISO(now);
}

export function addDaysISO(baseISO: string, days: number): string {
  const [y, m, d] = baseISO.split('-').map(Number);
  const dt = new Date(y, m - 1, d);
  dt.setDate(dt.getDate() + days);
  return formatDateISO(dt);
}

export function tomorrowISO(now: Date = new Date()): string {
  return addDaysISO(todayISO(now), 1);
}

export function nextWeekISO(now: Date = new Date()): string {
  return addDaysISO(todayISO(now), 7);
}

export function isSameLocalDay(timestampMs: number | null | undefined, dateISO: string): boolean {
  if (!timestampMs) return false;
  return formatDateISO(new Date(timestampMs)) === dateISO;
}

export function formatFriendlyDate(dateISO: string, today = todayISO()): string {
  if (dateISO === today) return 'Today';
  if (dateISO === addDaysISO(today, 1)) return 'Tomorrow';
  if (dateISO === addDaysISO(today, -1)) return 'Yesterday';
  const [y, m, d] = dateISO.split('-').map(Number);
  if (!y || !m || !d) return dateISO;
  const dt = new Date(y, m - 1, d);
  return dt.toLocaleDateString(undefined, {
    weekday: 'short',
    month: 'short',
    day: 'numeric',
    year: y !== new Date().getFullYear() ? 'numeric' : undefined,
  });
}

export function formatRelativeTime(ms: number | null): string {
  if (!ms) return 'Never';
  const diffSec = Math.max(0, Math.floor((Date.now() - ms) / 1000));
  if (diffSec < 15) return 'Just now';
  if (diffSec < 60) return `${diffSec}s ago`;
  const diffMin = Math.floor(diffSec / 60);
  if (diffMin < 60) return `${diffMin}m ago`;
  const diffHr = Math.floor(diffMin / 60);
  if (diffHr < 24) return `${diffHr}h ago`;
  return new Date(ms).toLocaleDateString();
}
