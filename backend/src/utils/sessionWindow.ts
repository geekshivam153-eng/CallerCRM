/**
 * Computes the exact UTC epoch millisecond timestamp of the NEXT daily reset
 * boundary (default 06:00 AM) in the branch's configured IANA timezone.
 *
 * Uses Intl.DateTimeFormat so it works accurately for IST, DST, or any IANA zone
 * without trusting any client clock.
 */
export function computeNextDailyResetEpochMs(
  nowEpochMs: number,
  timeZone: string = 'Asia/Kolkata',
  resetHour: number = 6,
  resetMinute: number = 0
): number {
  const parts = getZonedParts(nowEpochMs, timeZone);

  // Target calendar date in the branch timezone
  const currentMinutesOfDay = parts.hour * 60 + parts.minute;
  const resetMinutesOfDay = resetHour * 60 + resetMinute;

  // If current local time is already >= 06:00, reset is tomorrow at 06:00; otherwise today at 06:00
  const dayOffset = currentMinutesOfDay >= resetMinutesOfDay ? 1 : 0;

  return zonedWallTimeToEpochMs(
    parts.year,
    parts.month,
    parts.day + dayOffset,
    resetHour,
    resetMinute,
    0,
    timeZone
  );
}

interface ZonedParts {
  year: number;
  month: number;
  day: number;
  hour: number;
  minute: number;
  second: number;
}

function getZonedParts(epochMs: number, timeZone: string): ZonedParts {
  const formatter = new Intl.DateTimeFormat('en-US', {
    timeZone,
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit',
    second: '2-digit',
    hourCycle: 'h23',
  });

  const map: Record<string, number> = {};
  for (const part of formatter.formatToParts(new Date(epochMs))) {
    if (part.type !== 'literal') {
      map[part.type] = Number(part.value);
    }
  }

  return {
    year: map.year,
    month: map.month,
    day: map.day,
    hour: map.hour,
    minute: map.minute,
    second: map.second,
  };
}

function zonedWallTimeToEpochMs(
  year: number,
  month: number,
  day: number,
  hour: number,
  minute: number,
  second: number,
  timeZone: string
): number {
  // Initial UTC guess (Date.UTC normalizes month/day overflow cleanly)
  const utcGuess = Date.UTC(year, month - 1, day, hour, minute, second);
  const guessParts = getZonedParts(utcGuess, timeZone);
  const representedUtc = Date.UTC(
    guessParts.year,
    guessParts.month - 1,
    guessParts.day,
    guessParts.hour,
    guessParts.minute,
    guessParts.second
  );
  const offsetMs = representedUtc - utcGuess;
  const adjusted = utcGuess - offsetMs;

  // Second pass handles rare DST transition boundaries
  const verifyParts = getZonedParts(adjusted, timeZone);
  const verifyUtc = Date.UTC(
    verifyParts.year,
    verifyParts.month - 1,
    verifyParts.day,
    verifyParts.hour,
    verifyParts.minute,
    verifyParts.second
  );
  const targetUtc = Date.UTC(year, month - 1, day, hour, minute, second);
  return adjusted + (targetUtc - verifyUtc);
}
