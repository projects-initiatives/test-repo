import { describe, expect, it, vi } from 'vitest';
import { HttpMonitorApi, MonitorApiError } from '../src/api/monitor-api';
import { MockMonitorApi } from '../src/mocks/mock-monitor-data';
import { DEFAULT_MONITOR_FILTERS } from '../src/models/monitor';

describe('MockMonitorApi', () => {
  it('returns all 4 mock services with expected statuses on default scope (EVAL-06)', async () => {
    const api = new MockMonitorApi({ delayMs: 0 });
    const snapshot = await api.getSnapshot(DEFAULT_MONITOR_FILTERS);

    expect(snapshot.appliedFilters).toEqual({
      healthCheckType: 'all',
      metricCriticality: 'all',
    });
    expect(snapshot.services).toHaveLength(4);

    const byId = new Map(snapshot.services.map((service) => [service.id, service]));
    expect(byId.get('orders-api')?.status).toBe('GREEN');
    expect(byId.get('payments-api')?.status).toBe('AMBER');
    expect(byId.get('inventory-service')?.status).toBe('RED');
    expect(byId.get('notifications-service')?.status).toBe('RED');
  });

  it('recalculates status by healthCheckType without mutating raw results (EVAL-07)', async () => {
    const api = new MockMonitorApi({ delayMs: 0 });

    const startupSnapshot = await api.getSnapshot({
      healthCheckType: 'startup',
      metricCriticality: 'all',
    });
    const inventoryStartup = startupSnapshot.services.find((s) => s.id === 'inventory-service');
    expect(inventoryStartup?.status).toBe('GREEN');
    expect(inventoryStartup?.healthChecks).toHaveLength(1);
    expect(inventoryStartup?.healthChecks[0].type).toBe('startup');

    const fullSnapshot = await api.getSnapshot(DEFAULT_MONITOR_FILTERS);
    const inventoryFull = fullSnapshot.services.find((s) => s.id === 'inventory-service');
    expect(inventoryFull?.status).toBe('RED');
    expect(inventoryFull?.healthChecks).toHaveLength(3);
  });

  it('recalculates status by metricCriticality (EVAL-07)', async () => {
    const api = new MockMonitorApi({ delayMs: 0 });

    const redOnlySnapshot = await api.getSnapshot({
      healthCheckType: 'all',
      metricCriticality: 'red',
    });
    const paymentsRedOnly = redOnlySnapshot.services.find((s) => s.id === 'payments-api');
    expect(paymentsRedOnly?.status).toBe('GREEN');
    expect(paymentsRedOnly?.metrics).toHaveLength(1);
    expect(paymentsRedOnly?.metrics[0].criticality).toBe('red');
  });

  it('resolves mixed scope results using RED > AMBER > GREEN precedence (EVAL-02..EVAL-05)', async () => {
    const api = new MockMonitorApi({ delayMs: 0 });

    const scoped = await api.getSnapshot({
      healthCheckType: 'liveness',
      metricCriticality: 'amber',
    });
    const notifications = scoped.services.find((s) => s.id === 'notifications-service');
    // liveness is UP, and only the amber metric (notification_retries_total) is in scope
    expect(notifications?.status).toBe('AMBER');
    expect(notifications?.summaryReason).toBe('1 amber metric');
  });

  it('supports 0 configured services (CFG-01)', async () => {
    const api = new MockMonitorApi({ services: [], delayMs: 0 });
    const snapshot = await api.getSnapshot(DEFAULT_MONITOR_FILTERS);

    expect(snapshot.services).toEqual([]);
  });
});

describe('HttpMonitorApi', () => {
  it('requests /api/services with filter query params, Accept header, and AbortSignal', async () => {
    const mockFetch = vi.fn<typeof fetch>().mockResolvedValue(
      new Response(
        JSON.stringify({
          refreshedAt: '2026-12-09T14:32:05Z',
          appliedFilters: { healthCheckType: 'readiness', metricCriticality: 'red' },
          services: [
            {
              id: 'orders-api',
              name: 'Orders API',
              baseUrl: 'https://orders.internal',
              port: 8443,
              pollingInterval: '30s',
              status: 'GREEN',
              summaryReason: 'All checks OK',
              statusExplanation: 'All checks are UP.',
              lastEvaluatedAt: '2026-12-09T14:32:02Z',
              healthChecks: [
                {
                  type: 'readiness',
                  endpoint: '/q/health/ready',
                  outcome: 'UP',
                  lastCheckedAt: '2026-12-09T14:32:02Z',
                  durationMs: 42,
                  error: null,
                },
              ],
              metrics: [],
            },
          ],
        }),
        { status: 200, headers: { 'Content-Type': 'application/json' } },
      ),
    );

    const controller = new AbortController();
    const api = new HttpMonitorApi('/api', mockFetch);
    const snapshot = await api.getSnapshot(
      { healthCheckType: 'readiness', metricCriticality: 'red' },
      controller.signal,
    );

    expect(mockFetch).toHaveBeenCalledTimes(1);
    const [calledUrl, calledInit] = mockFetch.mock.calls[0];
    expect(calledUrl).toBe('/api/services?healthCheckType=readiness&metricCriticality=red');
    expect(calledInit?.headers).toEqual({ Accept: 'application/json' });
    expect(calledInit?.signal).toBe(controller.signal);

    expect(snapshot.refreshedAt).toBe('2026-12-09T14:32:05Z');
    expect(snapshot.services).toHaveLength(1);
    expect(snapshot.services[0].id).toBe('orders-api');
  });

  it('throws MonitorApiError with HTTP_ERROR on non-OK HTTP status', async () => {
    const mockFetch = vi.fn<typeof fetch>().mockResolvedValue(
      new Response('Service Unavailable', { status: 503 }),
    );

    const api = new HttpMonitorApi('/api', mockFetch);
    await expect(api.getSnapshot(DEFAULT_MONITOR_FILTERS)).rejects.toMatchObject({
      name: 'MonitorApiError',
      code: 'HTTP_ERROR',
      status: 503,
    });
  });

  it('throws MonitorApiError with INVALID_RESPONSE on malformed JSON payload', async () => {
    const mockFetch = vi.fn<typeof fetch>().mockResolvedValue(
      new Response(JSON.stringify({ unexpected: true }), { status: 200 }),
    );

    const api = new HttpMonitorApi('/api', mockFetch);
    await expect(api.getSnapshot(DEFAULT_MONITOR_FILTERS)).rejects.toBeInstanceOf(MonitorApiError);
    await expect(api.getSnapshot(DEFAULT_MONITOR_FILTERS)).rejects.toMatchObject({
      code: 'INVALID_RESPONSE',
    });
  });
});
