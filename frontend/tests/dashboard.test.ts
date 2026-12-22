import filtered from '../../contracts/examples/services-filtered.json';
import incomplete from '../../contracts/examples/services-incomplete.json';
import { HttpMonitorApi } from '../src/api/monitor-api';
import type { MonitorDataSource } from '../src/models/monitor';
import { afterEach, expect, it, vi } from 'vitest';
import '../src/components/monitor-app';
import { MockMonitorApi } from '../src/mocks/mock-monitor-data';
import { DEFAULT_MONITOR_FILTERS } from '../src/models/monitor';

function mount(api: MonitorDataSource = new MockMonitorApi({ delayMs: 0 })) {
  const app = document.createElement('monitor-app');
  app.dataSource = api;
  document.body.append(app);
  const root = app.shadowRoot!;
  const rows = () => root.querySelectorAll<HTMLButtonElement>('.service');
  const change = (index: number, value: string) => {
    const input = root.querySelectorAll('select')[index];
    input.value = value;
    input.dispatchEvent(new Event('change'));
  };
  return { app, root, rows, change };
}

afterEach(() => {
  document.body.replaceChildren();
  vi.useRealTimers();
});

it('pairs each status with a distinct decorative shape and a visible label', async () => {
  const { root } = mount();
  await vi.waitFor(() => expect(root.querySelectorAll('.badge')).toHaveLength(5));
  const badges = [...root.querySelectorAll('.badge')];
  expect(badges.map(b => b.textContent?.trim().split(' ').pop())).toEqual([
    'GREEN', 'AMBER', 'RED', 'RED', 'UNDETERMINED',
  ]);
  expect(new Set(badges.map(b => b.querySelector('[aria-hidden=true]')?.textContent)).size).toBe(4);
  expect(root.querySelector('.scope')?.textContent).toContain('All checks · All status criticalities');
  expect(root.querySelector('header')?.textContent).toContain('Auto-refresh 30s');
});

it('shows the selected service, errors, metric sample times, explanation, and toggles closed', async () => {
  const { app, rows, root } = mount();
  await vi.waitFor(() => expect(rows()).toHaveLength(5));
  rows()[1].click();
  await app.updateComplete;
  expect(root.querySelector('aside')?.textContent).toContain('payment_declines_total');
  expect(root.querySelector('article')?.textContent).toContain('1,024 declines');
  rows()[1].click();
  await app.updateComplete;
  expect(rows()[1].getAttribute('aria-expanded')).toBe('false');
  expect(root.querySelector('article')).toBeNull();
  rows()[2].click();
  await app.updateComplete;
  expect(root.querySelector('h2')?.textContent).toBe('Inventory Service');
  expect(root.querySelector('article')?.textContent).toContain('Error');
  expect(root.querySelector('article')?.textContent).toContain('Last sampled');
  expect(root.querySelector('article')?.textContent).toContain('DOWN');
});

it('keeps selection and ignores a late response when both filters change', async () => {
  const api = new MockMonitorApi({ delayMs: 0 });
  const spy = vi.spyOn(api, 'getSnapshot');
  const { app, root, rows, change } = mount(api);
  await vi.waitFor(() => expect(rows()).toHaveLength(5));
  rows()[1].click();
  const old = await api.getSnapshot(DEFAULT_MONITOR_FILTERS);
  let finish!: () => void;
  spy.mockImplementationOnce(() => new Promise(resolve => { finish = () => resolve(old); }));
  change(0, 'startup');
  change(1, 'red');
  expect(spy.mock.calls[2][1]?.aborted).toBe(true);
  await vi.waitFor(() => expect(root.querySelector('.scope')?.textContent).toContain('Startup · Red'));
  finish();
  await app.updateComplete;
  expect(root.querySelector('h2')?.textContent).toBe('Payments API');
  expect(rows()[1].textContent).toContain('GREEN');
  expect(rows()[2].textContent).toContain('GREEN');
  expect(root.querySelectorAll('tr.out-of-scope').length).toBeGreaterThan(0);
});

it('refreshes manually and every 30 seconds until disconnected', async () => {
  vi.useFakeTimers();
  const api = new MockMonitorApi({ delayMs: 0 });
  const spy = vi.spyOn(api, 'getSnapshot');
  const { app, root } = mount(api);
  await vi.advanceTimersByTimeAsync(0);
  root.querySelector<HTMLButtonElement>('.refresh')!.click();
  await vi.advanceTimersByTimeAsync(30_000);
  expect(spy).toHaveBeenCalledTimes(3);
  app.remove();
  await vi.advanceTimersByTimeAsync(60_000);
  expect(spy).toHaveBeenCalledTimes(3);
});

it('shows loading and handles zero services', async () => {
  const { root } = mount(new MockMonitorApi({ services: [], delayMs: 50 }));
  await Promise.resolve();
  expect(root.textContent).toContain('Loading services');
  await vi.waitFor(() => expect(root.textContent).toContain('No services configured'));
});

it('retains the last good scope on failure and supports retry', async () => {
  const api = new MockMonitorApi({ delayMs: 0 });
  const { root, change, rows } = mount(api);
  await vi.waitFor(() => expect(rows()).toHaveLength(5));
  vi.spyOn(api, 'getSnapshot').mockRejectedValueOnce(new Error('private data'));
  change(1, 'red');
  await vi.waitFor(() => expect(root.querySelector('[role=alert]')).toBeTruthy());
  expect(root.textContent).not.toContain('private data');
  expect(root.querySelectorAll('select')[1].value).toBe('all');
  expect(rows()[1].textContent).toContain('AMBER');
  root.querySelector<HTMLButtonElement>('.refresh')!.click();
  await vi.waitFor(() => expect(root.querySelector('[role=alert]')).toBeNull());
});


it('renders excluded metrics and undetermined services from the HTTP contract', async () => {
  const fetchFn = vi.fn<typeof fetch>()
    .mockResolvedValueOnce(Response.json(filtered))
    .mockResolvedValueOnce(Response.json(incomplete));
  const { root, app, rows, change } = mount(new HttpMonitorApi('/api', fetchFn));
  await vi.waitFor(() => expect(rows()).toHaveLength(2));
  rows()[0].click();
  await app.updateComplete;
  expect(root.querySelector('article')?.textContent).toContain('Excluded from scope');
  change(1, 'all');
  await vi.waitFor(() => expect(rows()[0].textContent).toContain('UNDETERMINED'));
  expect(root.querySelector('article')?.textContent).toContain('METRIC_NOT_FOUND');
  rows()[1].click();
  await app.updateComplete;
  expect(root.querySelector('article')?.textContent).toContain('PENDING');
  expect(root.querySelector('article')?.textContent).toContain('Waiting for the first poll.');
  expect(rows()[1].querySelector('time')).toBeNull();
});
