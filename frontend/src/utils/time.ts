const clock = new Intl.DateTimeFormat(undefined, { timeStyle: 'medium' });
export function localTime(date: Date) {
  return clock.format(date);
}
