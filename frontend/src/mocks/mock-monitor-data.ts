import type {
  HealthCheckResult,
  MonitorDataSource,
  MonitorFilters,
  MonitorSnapshot,
  MonitoredService,
  ServiceStatus,
  WatchedMetricResult,
} from '../models/monitor';

/**
 * Raw mock service data before filter-scope evaluation.
 * Kept separate from evaluated output so changing filters never destroys
 * underlying monitoring results (EVAL-07).
 */
export interface RawMockService {
  readonly id: string;
  readonly name: string;
  readonly baseUrl: string;
  readonly port?: number | null;
  readonly pollingInterval: string;
  readonly lastEvaluatedAt: string;
  readonly healthChecks: readonly Omit<HealthCheckResult, 'includedInScope'>[];
  readonly metrics: readonly Omit<WatchedMetricResult, 'includedInScope'>[];
}

export const MOCK_RAW_SERVICES: readonly RawMockService[] = [
  {
    id: 'orders-api',
    name: 'Orders API',
    baseUrl: 'https://orders.internal',
    port: 8443,
    pollingInterval: '30s',
    lastEvaluatedAt: '2026-12-09T14:32:02Z',
    healthChecks: [
      {
        type: 'startup',
        endpoint: '/q/health/started',
        outcome: 'UP',
        lastCheckedAt: '2026-12-09T14:32:02Z',
        durationMs: 24,
        error: null,
      },
      {
        type: 'readiness',
        endpoint: '/q/health/ready',
        outcome: 'UP',
        lastCheckedAt: '2026-12-09T14:32:02Z',
        durationMs: 48,
        error: null,
      },
      {
        type: 'liveness',
        endpoint: '/q/health/live',
        outcome: 'UP',
        lastCheckedAt: '2026-12-09T14:32:02Z',
        durationMs: 19,
        error: null,
      },
    ],
    metrics: [
      {
        name: 'http_server_requests_total',
        endpoint: '/q/metrics',
        type: 'Counter',
        value: 420,
        unit: 'requests',
        formattedValue: '420',
        thresholds: [{
          operator: '>=',
          value: 1000,
          unit: 'requests',
          window: '5m',
          formatted: '>= 1,000 / 5m',
        }],
        criticality: 'amber',
        state: 'OK',
        lastSampledAt: '2026-12-09T14:32:02Z',
      },
      {
        name: 'jvm_memory_used_bytes',
        endpoint: '/q/metrics',
        type: 'Gauge',
        value: 0.65,
        unit: 'GiB',
        formattedValue: '0.65 GiB',
        thresholds: [{
          operator: '>=',
          value: 1.5,
          unit: 'GiB',
          formatted: '>= 1.5 GiB',
        }],
        criticality: 'red',
        state: 'OK',
        lastSampledAt: '2026-12-09T14:32:02Z',
      },
    ],
  },
  {
    id: 'payments-api',
    name: 'Payments API',
    baseUrl: 'https://payments.internal',
    port: 8443,
    pollingInterval: '30s',
    lastEvaluatedAt: '2026-12-09T14:32:01Z',
    healthChecks: [
      {
        type: 'readiness',
        endpoint: '/q/health/ready',
        outcome: 'UP',
        lastCheckedAt: '2026-12-09T14:32:01Z',
        durationMs: 82,
        error: null,
      },
      {
        type: 'liveness',
        endpoint: '/q/health/live',
        outcome: 'UP',
        lastCheckedAt: '2026-12-09T14:32:01Z',
        durationMs: 41,
        error: null,
      },
    ],
    metrics: [
      {
        name: 'payment_declines_total',
        endpoint: '/q/metrics',
        type: 'Counter',
        value: 1024,
        unit: 'declines',
        formattedValue: '1,024',
        thresholds: [{
          operator: '>=',
          value: 1000,
          unit: 'declines',
          window: '5m',
          formatted: '>= 1,000 / 5m',
        }],
        criticality: 'amber',
        state: 'AMBER',
        lastSampledAt: '2026-12-09T14:32:01Z',
      },
      {
        name: 'jvm_memory_used_bytes',
        endpoint: '/q/metrics',
        type: 'Gauge',
        value: 0.9,
        unit: 'GiB',
        formattedValue: '0.9 GiB',
        thresholds: [{
          operator: '>=',
          value: 1.5,
          unit: 'GiB',
          formatted: '>= 1.5 GiB',
        }],
        criticality: 'red',
        state: 'OK',
        lastSampledAt: '2026-12-09T14:32:01Z',
      },
    ],
  },
  {
    id: 'inventory-service',
    name: 'Inventory Service',
    baseUrl: 'https://inventory.internal',
    port: 8080,
    pollingInterval: '15s',
    lastEvaluatedAt: '2026-12-09T14:31:59Z',
    healthChecks: [
      {
        type: 'startup',
        endpoint: '/q/health/started',
        outcome: 'UP',
        lastCheckedAt: '2026-12-09T14:31:59Z',
        durationMs: 18,
        error: null,
      },
      {
        type: 'readiness',
        endpoint: '/q/health/ready',
        outcome: 'DOWN',
        lastCheckedAt: '2026-12-09T14:31:59Z',
        durationMs: 112,
        error: 'HTTP 503 Service Unavailable: database connection pool exhausted',
      },
      {
        type: 'liveness',
        endpoint: '/q/health/live',
        outcome: 'TIMED_OUT',
        lastCheckedAt: '2026-12-09T14:31:59Z',
        durationMs: 5000,
        error: 'Request timed out after 5000 ms',
      },
    ],
    metrics: [
      {
        name: 'inventory_sync_lag_seconds',
        endpoint: '/q/metrics',
        type: 'Gauge',
        value: 12,
        unit: 's',
        formattedValue: '12 s',
        thresholds: [{
          operator: '>',
          value: 60,
          unit: 's',
          formatted: '> 60 s',
        }],
        criticality: 'amber',
        state: 'OK',
        lastSampledAt: '2026-12-09T14:31:59Z',
      },
    ],
  },
  {
    id: 'notifications-service',
    name: 'Notifications Service',
    baseUrl: 'https://notifications.internal',
    port: 8084,
    pollingInterval: '30s',
    lastEvaluatedAt: '2026-12-09T14:31:55Z',
    healthChecks: [
      {
        type: 'startup',
        endpoint: '/q/health/started',
        outcome: 'UNREACHABLE',
        lastCheckedAt: '2026-12-09T14:31:55Z',
        durationMs: null,
        error: 'Connection refused by notifications.internal:8084',
      },
      {
        type: 'readiness',
        endpoint: '/q/health/ready',
        outcome: 'INVALID_RESPONSE',
        lastCheckedAt: '2026-12-09T14:31:55Z',
        durationMs: 37,
        error: 'Invalid response: expected JSON health payload, received text/html',
      },
      {
        type: 'liveness',
        endpoint: '/q/health/live',
        outcome: 'UP',
        lastCheckedAt: '2026-12-09T14:31:55Z',
        durationMs: 29,
        error: null,
      },
    ],
    metrics: [
      {
        name: 'jvm_memory_used_bytes',
        endpoint: '/q/metrics',
        type: 'Gauge',
        value: 1.72,
        unit: 'GiB',
        formattedValue: '1.72 GiB',
        thresholds: [{
          operator: '>=',
          value: 1.5,
          unit: 'GiB',
          formatted: '>= 1.5 GiB',
        }],
        criticality: 'red',
        state: 'RED',
        lastSampledAt: '2026-12-09T14:31:55Z',
      },
      {
        name: 'notification_retries_total',
        endpoint: '/q/metrics',
        type: 'Counter',
        value: 340,
        unit: 'retries',
        formattedValue: '340',
        thresholds: [{
          operator: '>=',
          value: 200,
          unit: 'retries',
          window: '5m',
          formatted: '>= 200 / 5m',
        }],
        criticality: 'amber',
        state: 'AMBER',
        lastSampledAt: '2026-12-09T14:31:55Z',
      },
    ],
  },
];

function capitalize(value: string): string {
  return value.charAt(0).toUpperCase() + value.slice(1);
}

function formatOutcomeLabel(outcome: HealthCheckResult['outcome']): string {
  switch (outcome) {
    case 'DOWN':
      return 'down';
    case 'UNREACHABLE':
      return 'unreachable';
    case 'TIMED_OUT':
      return 'timed out';
    case 'INVALID_RESPONSE':
      return 'invalid response';
    case 'ERROR':
    case 'PENDING':
      return outcome.toLowerCase();
    case 'UP':
      return 'up';
  }
}

/**
 * Mock-only simulation of backend filter-scope evaluation (EVAL-02..EVAL-07).
 * In production, the Quarkus backend is the single source of truth for
 * status calculation and explanations.
 */
export function evaluateServiceForScope(
  raw: RawMockService,
  filters: MonitorFilters,
): MonitoredService {
  const healthChecks = raw.healthChecks.map(check => ({
    ...check,
    includedInScope: filters.healthCheckType === 'all' || check.type === filters.healthCheckType,
  }));
  const metrics = raw.metrics.map(metric => ({
    ...metric,
    includedInScope: filters.metricCriticality === 'all' || metric.criticality === filters.metricCriticality,
  }));
  const failingChecks = healthChecks.filter(check => check.includedInScope && check.outcome !== 'UP');
  const redMetrics = metrics.filter(metric => metric.includedInScope && metric.state === 'RED');
  const amberMetrics = metrics.filter(metric => metric.includedInScope && metric.state === 'AMBER');

  let status: ServiceStatus = 'GREEN';
  if (failingChecks.length > 0 || redMetrics.length > 0) {
    status = 'RED';
  } else if (![...healthChecks, ...metrics].some(signal => signal.includedInScope)) {
    status = null;
  } else if (amberMetrics.length > 0) {
    status = 'AMBER';
  }

  let summaryReason = 'All checks OK';
  let statusExplanation = 'All scoped health checks are UP and no watched metrics breached a threshold.';

  if (status === null) {
    summaryReason = statusExplanation = 'No signals in the selected scope.';
  } else if (status === 'RED') {
    const parts: string[] = [];
    if (failingChecks.length === 1) {
      const check = failingChecks[0];
      summaryReason = `${capitalize(check.type)} endpoint ${formatOutcomeLabel(check.outcome)}`;
      parts.push(
        `${capitalize(check.type)} endpoint (${check.endpoint}) is ${formatOutcomeLabel(check.outcome)}.`,
      );
    } else if (failingChecks.length > 1) {
      summaryReason = `${failingChecks.length} health checks failing`;
      const names = failingChecks
        .map((check) => `${capitalize(check.type)} (${check.endpoint}: ${formatOutcomeLabel(check.outcome)})`)
        .join(', ');
      parts.push(`Failing health checks: ${names}.`);
    }

    if (redMetrics.length === 1) {
      const metric = redMetrics[0];
      if (failingChecks.length === 0) {
        summaryReason = `${metric.name} breached red threshold`;
      }
      parts.push(`${metric.name} breached its red threshold.`);
    } else if (redMetrics.length > 1) {
      if (failingChecks.length === 0) {
        summaryReason = `${redMetrics.length} red metrics`;
      }
      parts.push(`Red metrics breached: ${redMetrics.map((m) => m.name).join(', ')}.`);
    }

    if (amberMetrics.length > 0) {
      parts.push(`Also breached amber threshold: ${amberMetrics.map((m) => m.name).join(', ')}.`);
    }

    statusExplanation = parts.join(' ');
  } else if (status === 'AMBER') {
    if (amberMetrics.length === 1) {
      summaryReason = '1 amber metric';
      statusExplanation = `${amberMetrics[0].name} breached its amber threshold. No health checks or red metrics are failing.`;
    } else {
      summaryReason = `${amberMetrics.length} amber metrics`;
      statusExplanation = `Metrics breached amber thresholds: ${amberMetrics.map((m) => m.name).join(', ')}. No health checks or red metrics are failing.`;
    }
  }

  return {
    id: raw.id,
    name: raw.name,
    baseUrl: raw.baseUrl,
    port: raw.port ?? null,
    pollingInterval: raw.pollingInterval,
    status,
    summaryReason,
    statusExplanation,
    lastCheckedAt: raw.lastEvaluatedAt,
    lastEvaluatedAt: raw.lastEvaluatedAt,
    healthChecks,
    metrics,
  };
}

export interface MockMonitorApiOptions {
  services?: readonly RawMockService[];
  delayMs?: number;
}

export class MockMonitorApi implements MonitorDataSource {
  private readonly services: readonly RawMockService[];
  private readonly delayMs: number;

  constructor(options: MockMonitorApiOptions = {}) {
    this.services = options.services ?? MOCK_RAW_SERVICES;
    this.delayMs = options.delayMs ?? 120;
  }

  async getSnapshot(filters: MonitorFilters, signal?: AbortSignal): Promise<MonitorSnapshot> {
    if (signal?.aborted) {
      throw new DOMException('Request was aborted', 'AbortError');
    }

    if (this.delayMs > 0) {
      await new Promise<void>((resolve, reject) => {
        const timer = setTimeout(() => {
          signal?.removeEventListener('abort', onAbort);
          resolve();
        }, this.delayMs);

        const onAbort = () => {
          clearTimeout(timer);
          reject(new DOMException('Request was aborted', 'AbortError'));
        };

        signal?.addEventListener('abort', onAbort, { once: true });
      });
    }

    return {
      services: this.services.map((service) => evaluateServiceForScope(service, filters)),
      appliedFilters: { ...filters },
      refreshedAt: new Date().toISOString(),
    };
  }
}
