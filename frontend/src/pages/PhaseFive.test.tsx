import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { cleanup, fireEvent, render, screen } from '@testing-library/react';
import { MemoryRouter, useLocation } from 'react-router-dom';
import { App } from '../App';
import { rooms, explain } from '../services/rooms';
import {
  countdown,
  invitation,
  megabytes,
  normalizeCode,
  remainingSeconds,
  validCode,
} from '../utils/room';

beforeEach(() => {
  vi.stubGlobal('scrollTo', vi.fn());
});
afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
  vi.unstubAllGlobals();
});

function Address() {
  const location = useLocation();
  return <output data-testid="url">{location.pathname + location.hash}</output>;
}
function open(path: string) {
  render(
    <MemoryRouter initialEntries={[path]}>
      <App />
      <Address />
    </MemoryRouter>,
  );
}
it('links to both entry flows and supports theme changes', () => {
  open('/');
  expect(screen.getByText('Create room').getAttribute('href')).toBe('/create');
  expect(screen.getByText('Join room').getAttribute('href')).toBe('/join');
  fireEvent.click(screen.getByLabelText('Switch to dark theme'));
  expect(document.documentElement.dataset.theme).toBe('dark');
  fireEvent.click(screen.getByLabelText('Switch to light theme'));
});
it('keeps a scanned invitation in the form and removes it from the address before joining', async () => {
  const join = vi.spyOn(rooms, 'join');
  open('/join#abcde');
  expect(
    (screen.getByLabelText('Invitation code') as HTMLInputElement).value,
  ).toBe('ABCDE');
  await screen.findByText('/join', { selector: 'output' });
  expect(join).not.toHaveBeenCalled();
  expect(invitation('ABCDE')).toBe(location.origin + '/join#ABCDE');
});
it('blocks invalid codes and presents full-room errors for valid requests', async () => {
  const join = vi
    .spyOn(rooms, 'join')
    .mockRejectedValue({ isAxiosError: true, response: { status: 409 } });
  open('/join');
  const field = screen.getByLabelText('Invitation code');
  const submit = screen.getByRole('button', { name: 'Join room' });
  fireEvent.change(field, { target: { value: 'AB123' } });
  fireEvent.click(submit);
  expect(screen.getByRole('alert').textContent).toMatch(/five letters/);
  expect(join).not.toHaveBeenCalled();
  fireEvent.change(field, { target: { value: ' xyZab ' } });
  fireEvent.click(submit);
  await screen.findByText(/Room full/);
  expect(join).toHaveBeenCalledWith('XYZAB');
});
it('checks the lifetime and leaves an uncertain create for manual review', async () => {
  const create = vi
    .spyOn(rooms, 'create')
    .mockRejectedValue(new Error('offline'));
  open('/create');
  fireEvent.click(screen.getByText('Set custom duration'));
  const field = screen.getByLabelText(/Minutes/);
  const submit = screen.getByRole('button', { name: 'Create room' });
  for (const value of ['0', '1.5', '1441', '']) {
    fireEvent.change(field, { target: { value } });
    fireEvent.click(submit);
    expect(screen.getByRole('alert').textContent).toMatch(/whole number/);
  }
  expect(create).not.toHaveBeenCalled();
  fireEvent.change(field, { target: { value: '1440' } });
  fireEvent.click(submit);
  expect(submit.hasAttribute('disabled')).toBe(true);
  await screen.findByText(/Could not confirm/);
  expect(create).toHaveBeenCalledExactlyOnceWith(1440);
});
it('handles a verified expired room and inaccessible links separately', async () => {
  const info = vi
    .spyOn(rooms, 'info')
    .mockRejectedValue({ isAxiosError: true, response: { status: 410 } });
  open('/rooms/378b72da-6a7a-4468-805e-83e87d97d446');
  await screen.findByRole('heading', { name: 'Room expired' });
  expect(info).toHaveBeenCalled();
  expect(
    explain({ isAxiosError: true, response: { status: 404 } }, 'join'),
  ).toMatch(/not found/);
});
it('rejects invalid room IDs without contacting the backend', () => {
  const info = vi.spyOn(rooms, 'info');
  open('/rooms/not-a-uuid');
  expect(screen.getByRole('heading').textContent).toBe('Page not found');
  expect(info).not.toHaveBeenCalled();
});
it('normalizes only English letters and uses decimal megabytes', () => {
  expect(normalizeCode(' AbCdE ')).toBe('ABCDE');
  expect(validCode(normalizeCode('aßbc'))).toBe(false);
  expect(validCode('ABCDEF')).toBe(false);
  expect(megabytes(100000000)).toBe('100');
});
it('uses server time plus elapsed time, rounds up and never runs negative', () => {
  const expiry = '2026-01-02T00:00:00Z',
    server = '2026-01-01T00:00:00Z';
  expect(countdown(remainingSeconds(expiry, server, 0))).toBe('24:00:00');
  expect(countdown(remainingSeconds(expiry, server, 86_399_900))).toBe(
    '00:00:01',
  );
  expect(remainingSeconds(expiry, server, 86_401_000)).toBe(0);
});
