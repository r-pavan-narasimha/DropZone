import { afterEach, expect, it, vi } from 'vitest';
import { cleanup, fireEvent, render, screen } from '@testing-library/react';
import axios from 'axios';
import { StatusPage } from './StatusPage';

afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
});

it('shows a failed check and manually retries through the proxy', async () => {
  const request = vi
    .spyOn(axios, 'get')
    .mockRejectedValueOnce(new Error('offline'))
    .mockResolvedValueOnce({ status: 200, data: { status: 'UP' } });
  render(<StatusPage />);
  await screen.findByText('Unable to connect');
  fireEvent.click(screen.getByRole('button', { name: 'Check again' }));
  await screen.findByText('Connected');
  expect(request).toHaveBeenCalledTimes(2);
  expect(request).toHaveBeenCalledWith(
    '/api/v1/health',
    expect.objectContaining({ timeout: 5000 }),
  );
});
it('distinguishes dependency failure from a network error', async () => {
  vi.spyOn(axios, 'get').mockResolvedValue({
    status: 503,
    data: { status: 'DOWN' },
  });
  render(<StatusPage />);
  await screen.findByText('Service unavailable');
});
it('does not treat a fallback HTML page as a healthy response', async () => {
  vi.spyOn(axios, 'get').mockResolvedValue({
    status: 200,
    data: '<html></html>',
  });
  render(<StatusPage />);
  await screen.findByText('Unable to connect');
});
