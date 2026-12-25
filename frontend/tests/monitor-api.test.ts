import full from '../../contracts/examples/services.json';
import filtered from '../../contracts/examples/services-filtered.json';
import incomplete from '../../contracts/examples/services-incomplete.json';
import empty from '../../contracts/examples/empty.json';
import { describe, expect, it, vi } from 'vitest';
import { createMonitorApi, HttpMonitorApi, mapSnapshotDto } from '../src/api/monitor-api';
import { MockMonitorApi } from '../src/mocks/mock-monitor-data';
import { DEFAULT_MONITOR_FILTERS } from '../src/models/monitor';

describe('MockMonitorApi', () => {
  it('returns all 5 mock services with expected OpenAPI statuses on default scope (EVAL-06)', async () => {
    const api = new MockMonitorApi({ delayMs: 0 });
    const snapshot = await api.getSnapshot(DEFAULT_MONITOR_FILTERS);

    expect(snapshot.appliedFilters).toEqual({
      healthCheckType: 'all',
      metricCriticality: 'all',
    });
    expect(snapshot.services).toHaveLength(5);

    const byId = new Map(snapshot.services.map((service) => [service.id, service]));
    expect(byId.get('orders-api')?.status).toBe('GREEN');
    expect(byId.get('payments-api')?.status).toBe('AMBER');
    expect(byId.get('inventory-service')?.status).toBe('RED');
    expect(byId.get('notifications-service')?.status).toBe('RED');
    expect(byId.get('billing-service')?.status).toBeNull();
    expect(byId.get('billing-service')?.lastCheckedAt).toBeNull();
    expect(byId.get('billing-service')?.healthChecks[0].outcome).toBe('PENDING');
    expect(byId.get('inventory-service')?.healthChecks[1]).toMatchObject({
      outcome: 'DOWN',
      httpStatus: 503,
    });
    expect(byId.get('inventory-service')?.healthChecks[2]).toMatchObject({
      outcome: 'ERROR',
      httpStatus: null,
    });
  });

  it('recalculates status by healthCheckType without mutating raw results (EVAL-07)', async () => {
    const api = new MockMonitorApi({ delayMs: 0 });

    const startupSnapshot = await api.getSnapshot({
      healthCheckType: 'startup',
      metricCriticality: 'all',
    });
    const inventoryStartup = startupSnapshot.services.find((s) => s.id === 'inventory-service');
    expect(inventoryStartup?.status).toBe('GREEN');
    expect(inventoryStartup?.healthChecks.map(check => check.includedInScope)).toEqual([true, false, false]);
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
    expect(paymentsRedOnly?.metrics.map(metric => metric.includedInScope)).toEqual([false, true]);
    expect(paymentsRedOnly?.metrics[1].criticality).toBe('red');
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
  it('uses HttpMonitorApi by default in createMonitorApi()', () => {
    expect(createMonitorApi()).toBeInstanceOf(HttpMonitorApi);
  });

  it('sends v1 query parameters and uses the returned scope and client refresh time', async () => {
    const mockFetch = vi.fn<typeof fetch>().mockResolvedValue(Response.json(filtered));
    const { signal } = new AbortController();
    const before = Date.now();
    const snapshot = await new HttpMonitorApi('/api/', mockFetch).getSnapshot(
      { healthCheckType: 'readiness', metricCriticality: 'red' }, signal,
    );
    expect(mockFetch).toHaveBeenCalledWith('/api/v1/services?healthType=readiness&criticality=red', {
      method: 'GET', headers: { Accept: 'application/json' }, signal,
    });
    expect(Date.parse(snapshot.refreshedAt)).toBeGreaterThanOrEqual(before);
    expect(snapshot.appliedFilters).toEqual({ healthCheckType: 'all', metricCriticality: 'red' });
    expect(snapshot.services[0].status).toBe('GREEN');
    expect(snapshot.services[0].metrics[0]).toMatchObject({ includedInScope: false, state: 'AMBER' });
  });

  it('keeps target failures in a successful response', () => {
    const { services } = mapSnapshotDto(full);
    expect(services.map(service => service.status)).toEqual(['AMBER', 'RED']);
    expect(services[1].healthChecks[0]).toMatchObject({
      outcome: 'ERROR', httpStatus: null, error: 'TIMEOUT: Request timed out.',
    });
    expect(services[0].metrics[1].value).toBe(0);
  });

  it('preserves multiple thresholds, zero duration and distinct cycle times', () => {
    const payload = structuredClone(full);
    const flight = payload.services[0];
    flight.healthChecks[0].durationMs = 0;
    flight.metrics[0].thresholds.push({ operator: '<', value: 1 });
    flight.lastEvaluatedAt = '2026-12-16T15:00:02Z';
    const service = mapSnapshotDto(payload).services[0];
    expect(service.metrics[0].thresholds).toEqual(flight.metrics[0].thresholds);
    expect(service.healthChecks[0].durationMs).toBe(0);
    expect(service.lastCheckedAt).toBe(flight.lastCheckedAt);
    expect(service.lastEvaluatedAt).toBe(flight.lastEvaluatedAt);
  });

  it('accepts empty and incomplete snapshots', () => {
    expect(mapSnapshotDto(empty).services).toEqual([]);
    const { services } = mapSnapshotDto(incomplete);
    expect(services[0].status).toBeNull();
    expect(services[0].metrics[1].error).toContain('METRIC_NOT_FOUND');
    expect(services[1].lastCheckedAt).toBeNull();
    expect(services[1].healthChecks[0].outcome).toBe('PENDING');
  });

  it.each([400, 500])('exposes the safe API message for HTTP %i', async status => {
    const api = new HttpMonitorApi('/api', async () => Response.json({ message: 'Request failed' }, { status }));
    await expect(api.getSnapshot(DEFAULT_MONITOR_FILTERS)).rejects.toMatchObject({
      code: 'HTTP_ERROR', status, message: 'Request failed',
    });
  });

  it.each(['invalid JSON', '{}', JSON.stringify({ ...full, services: [{}] })])(
    'rejects malformed responses', async body => {
      const api = new HttpMonitorApi('/api', async () => new Response(body));
      await expect(api.getSnapshot(DEFAULT_MONITOR_FILTERS)).rejects.toMatchObject({ code: 'INVALID_RESPONSE' });
    },
  );
});
