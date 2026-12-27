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
  readonly lastEvaluatedAt: string | null;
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
        httpStatus: 200,
        lastCheckedAt: '2026-12-09T14:32:02Z',
        durationMs: 24,
        error: null,
      },
      {
        type: 'readiness',
        endpoint: '/q/health/ready',
        outcome: 'UP',
        httpStatus: 200,
        lastCheckedAt: '2026-12-09T14:32:02Z',
        durationMs: 48,
        error: null,
      },
      {
        type: 'liveness',
        endpoint: '/q/health/live',
        outcome: 'UP',
        httpStatus: 200,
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
        durationMs: 15,
        error: null,
      },
      {
        name: 'jvm_memory_used_bytes',
        endpoint: '/q/metrics',
        type: 'Gauge',
        value: 0.65,
        unit: 'GiB',
        thresholds: [{
          operator: '>=',
          value: 1.5,
          unit: 'GiB',
        }],
        criticality: 'red',
        state: 'OK',
        lastSampledAt: '2026-12-09T14:32:02Z',
        durationMs: 15,
        error: null,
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
        httpStatus: 200,
        lastCheckedAt: '2026-12-09T14:32:01Z',
        durationMs: 82,
        error: null,
      },
      {
        type: 'liveness',
        endpoint: '/q/health/live',
        outcome: 'UP',
        httpStatus: 200,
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
        durationMs: 21,
        error: null,
      },
      {
        name: 'jvm_memory_used_bytes',
        endpoint: '/q/metrics',
        type: 'Gauge',
        value: 0.9,
        unit: 'GiB',
        thresholds: [{
          operator: '>=',
          value: 1.5,
          unit: 'GiB',
        }],
        criticality: 'red',
        state: 'OK',
        lastSampledAt: '2026-12-09T14:32:01Z',
        durationMs: 21,
        error: null,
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
        httpStatus: 200,
        lastCheckedAt: '2026-12-09T14:31:59Z',
        durationMs: 18,
        error: null,
      },
      {
        type: 'readiness',
        endpoint: '/q/health/ready',
        outcome: 'DOWN',
        httpStatus: 503,
        lastCheckedAt: '2026-12-09T14:31:59Z',
        durationMs: 112,
        error: 'HTTP_ERROR: Service Unavailable — database connection pool exhausted',
      },
      {
        type: 'liveness',
        endpoint: '/q/health/live',
        outcome: 'ERROR',
        httpStatus: null,
        lastCheckedAt: '2026-12-09T14:31:59Z',
        durationMs: 5000,
        error: 'TIMEOUT: Request timed out after 5000 ms',
      },
    ],
    metrics: [
      {
        name: 'inventory_sync_lag_seconds',
        endpoint: '/q/metrics',
        type: 'Gauge',
        value: 12,
        unit: 's',
        thresholds: [{
          operator: '>',
          value: 60,
          unit: 's',
        }],
        criticality: 'amber',
        state: 'OK',
        lastSampledAt: '2026-12-09T14:31:59Z',
        durationMs: 19,
        error: null,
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
        outcome: 'ERROR',
        httpStatus: null,
        lastCheckedAt: '2026-12-09T14:31:55Z',
        durationMs: 12,
        error: 'UNREACHABLE: Connection refused by notifications.internal:8084',
      },
      {
        type: 'readiness',
        endpoint: '/q/health/ready',
        outcome: 'ERROR',
        httpStatus: 200,
        lastCheckedAt: '2026-12-09T14:31:55Z',
        durationMs: 37,
        error: 'INVALID_RESPONSE: Expected JSON health payload, received text/html',
      },
      {
        type: 'liveness',
        endpoint: '/q/health/live',
        outcome: 'UP',
        httpStatus: 200,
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
        thresholds: [{
          operator: '>=',
          value: 1.5,
          unit: 'GiB',
        }],
        criticality: 'red',
        state: 'RED',
        lastSampledAt: '2026-12-09T14:31:55Z',
        durationMs: 25,
        error: null,
      },
      {
        name: 'notification_retries_total',
        endpoint: '/q/metrics',
        type: 'Counter',
        value: 340,
        unit: 'retries',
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
        durationMs: 25,
        error: null,
      },
    ],
  },
  {
    id: 'billing-service',
    name: 'Billing Service',
    baseUrl: 'https://billing.internal',
    port: 8085,
    pollingInterval: '30s',
    lastEvaluatedAt: '2026-12-09T14:32:00Z',
    healthChecks: [
      {
        type: 'readiness',
        endpoint: '/q/health/ready',
        outcome: 'PENDING',
        httpStatus: null,
        lastCheckedAt: null,
        durationMs: null,
        error: null,
      },
    ],
    metrics: [
      {
        name: 'billing_jobs_failed_total',
        endpoint: '/q/metrics',
        type: 'Counter',
        value: null,
        unit: 'jobs',
        thresholds: [{
          operator: '>=',
          value: 1,
          unit: 'jobs',
        }],
        criticality: 'amber',
        state: 'ERROR',
        lastSampledAt: '2026-12-09T14:32:00Z',
        durationMs: 18,
        error: 'METRIC_NOT_FOUND: Metric billing_jobs_failed_total was not present in /q/metrics.',
      },
    ],
  },
];

function capitalize(value: string): string {
  return value.charAt(0).toUpperCase() + value.slice(1);
}

function formatOutcomeLabel(check: HealthCheckResult): string {
  if (check.outcome === 'DOWN') return 'down';
  if (check.outcome === 'PENDING') return 'pending';
  if (check.outcome === 'UP') return 'up';
  if (check.error?.startsWith('TIMEOUT:')) return 'timed out';
  if (check.error?.startsWith('UNREACHABLE:')) return 'unreachable';
  if (check.error?.startsWith('INVALID_RESPONSE:')) return 'invalid response';
  return 'failed';
}

/**
 * Mock-only simulation of backend filter-scope evaluation (contracts/openapi.yaml).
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

  const scopedChecks = healthChecks.filter(check => check.includedInScope);
  const scopedMetrics = metrics.filter(metric => metric.includedInScope);
  const failingChecks = scopedChecks.filter(check => check.outcome === 'DOWN' || check.outcome === 'ERROR');
  const pendingChecks = scopedChecks.filter(check => check.outcome === 'PENDING');
  const redMetrics = scopedMetrics.filter(metric => metric.state === 'RED');
  const incompleteMetrics = scopedMetrics.filter(metric => metric.state === 'PENDING' || metric.state === 'ERROR');
  const amberMetrics = scopedMetrics.filter(metric => metric.state === 'AMBER');

  let status: ServiceStatus = 'GREEN';
  if (failingChecks.length > 0 || redMetrics.length > 0) {
    status = 'RED';
  } else if (
    scopedChecks.length + scopedMetrics.length === 0 ||
    pendingChecks.length > 0 ||
    incompleteMetrics.length > 0
  ) {
    status = null;
  } else if (amberMetrics.length > 0) {
    status = 'AMBER';
  }

  let summaryReason = 'All checks OK';
  let statusExplanation = 'All scoped health checks are UP and no watched metrics breached a threshold.';

  if (status === null) {
    if (scopedChecks.length + scopedMetrics.length === 0) {
      summaryReason = statusExplanation = 'No signals in the selected scope.';
    } else {
      const parts: string[] = [];
      if (pendingChecks.length > 0) {
        parts.push(`Pending health checks: ${pendingChecks.map(c => `${capitalize(c.type)} (${c.endpoint})`).join(', ')}.`);
      }
      if (incompleteMetrics.length > 0) {
        parts.push(`Incomplete metrics: ${incompleteMetrics.map(m => m.name).join(', ')}.`);
      }
      summaryReason = incompleteMetrics.length > 0
        ? `${incompleteMetrics[0].name} ${incompleteMetrics[0].state.toLowerCase()}`
        : 'Waiting for the first poll.';
      statusExplanation = parts.join(' ');
    }
  } else if (status === 'RED') {
    const parts: string[] = [];
    if (failingChecks.length === 1) {
      const check = failingChecks[0];
      summaryReason = `${capitalize(check.type)} endpoint ${formatOutcomeLabel(check)}`;
      parts.push(
        `${capitalize(check.type)} endpoint (${check.endpoint}) is ${formatOutcomeLabel(check)}.`,
      );
    } else if (failingChecks.length > 1) {
      summaryReason = `${failingChecks.length} health checks failing`;
      const names = failingChecks
        .map((check) => `${capitalize(check.type)} (${check.endpoint}: ${formatOutcomeLabel(check)})`)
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

  const anyChecked = healthChecks.some(check => check.lastCheckedAt !== null);

  return {
    id: raw.id,
    name: raw.name,
    baseUrl: raw.baseUrl,
    port: raw.port ?? null,
    pollingInterval: raw.pollingInterval,
    status,
    summaryReason,
    statusExplanation,
    lastCheckedAt: anyChecked ? raw.lastEvaluatedAt : null,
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
