import type {
  HealthCheckResult, MonitorDataSource, MonitorFilters, MonitorSnapshot,
  MonitoredService, WatchedMetricResult,
} from '../models/monitor';
import { MockMonitorApi } from '../mocks/mock-monitor-data';

export type MonitorApiErrorCode = 'HTTP_ERROR' | 'NETWORK_ERROR' | 'INVALID_RESPONSE';

export class MonitorApiError extends Error {
  readonly code: MonitorApiErrorCode;
  readonly status?: number;

  constructor(message: string, code: MonitorApiErrorCode, status?: number) {
    super(message);
    this.name = 'MonitorApiError';
    this.code = code;
    this.status = status;
  }
}

function invalid(): never {
  throw new MonitorApiError('Invalid services response.', 'INVALID_RESPONSE');
}

function record(value: unknown): Record<string, unknown> {
  if (!value || typeof value !== 'object' || Array.isArray(value)) invalid();
  return value as Record<string, unknown>;
}

function string(value: unknown) {
  return typeof value === 'string' ? value : invalid();
}

function number(value: unknown) {
  return typeof value === 'number' && Number.isFinite(value) ? value : invalid();
}

function choice<const T extends string>(value: unknown, ...allowed: T[]): T {
  return allowed.find(option => option === value) ?? invalid();
}

function list<T>(value: unknown, parse: (item: unknown) => T, required = false): T[] {
  if (!Array.isArray(value) || (required && !value.length)) invalid();
  return value.map(parse);
}

function time(value: unknown) {
  if (value === null) return null;
  const iso = string(value);
  return iso.endsWith('Z') && Number.isFinite(Date.parse(iso)) ? iso : invalid();
}

function integer(value: unknown, minimum: number, maximum = Number.MAX_SAFE_INTEGER) {
  const n = number(value);
  return Number.isInteger(n) && n >= minimum && n <= maximum ? n : invalid();
}

function signal(dto: Record<string, unknown>) {
  if (typeof dto.includedInScope !== 'boolean') invalid();
  const error = dto.error === null ? null : record(dto.error);
  const category = error && choice(error.category, 'UNREACHABLE', 'TIMEOUT', 'INVALID_RESPONSE',
    'HTTP_ERROR', 'METRIC_NOT_FOUND', 'AMBIGUOUS_METRIC');
  return {
    endpoint: string(dto.endpoint),
    includedInScope: dto.includedInScope,
    durationMs: dto.durationMs === null ? null : integer(dto.durationMs, 0),
    error: error && `${category}: ${string(error.message)}`,
  };
}

function healthCheck(value: unknown): HealthCheckResult {
  const dto = record(value);
  const types = { STARTUP: 'startup', READINESS: 'readiness', LIVENESS: 'liveness' } as const;
  return {
    ...signal(dto),
    type: types[choice(dto.type, 'STARTUP', 'READINESS', 'LIVENESS')],
    outcome: choice(dto.outcome, 'UP', 'DOWN', 'ERROR', 'PENDING'),
    lastCheckedAt: time(dto.checkedAt),
    httpStatus: dto.httpStatus === null ? null : integer(dto.httpStatus, 100, 599),
  };
}

function metric(value: unknown): WatchedMetricResult {
  const dto = record(value);
  return {
    ...signal(dto),
    id: string(dto.id),
    name: string(dto.name),
    type: choice(dto.type, 'COUNTER', 'GAUGE') === 'COUNTER' ? 'Counter' : 'Gauge',
    criticality: choice(dto.criticality, 'RED', 'AMBER') === 'RED' ? 'red' : 'amber',
    value: dto.value === null ? null : number(dto.value),
    unit: dto.unit === null ? null : string(dto.unit),
    thresholds: list(dto.thresholds, item => {
      const limit = record(item);
      return { operator: choice(limit.operator, '>', '>=', '<', '<='), value: number(limit.value) };
    }, true),
    state: choice(dto.result, 'OK', 'AMBER', 'RED', 'ERROR', 'PENDING'),
    lastSampledAt: time(dto.sampledAt),
  };
}

function service(value: unknown): MonitoredService {
  const dto = record(value);
  return {
    id: string(dto.id),
    name: string(dto.name),
    baseUrl: string(dto.baseUrl),
    pollingInterval: `${integer(dto.intervalSeconds, 1)}s`,
    status: dto.status === null ? null : choice(dto.status, 'GREEN', 'AMBER', 'RED'),
    summaryReason: string(dto.reason),
    statusExplanation: string(dto.reason),
    lastCheckedAt: time(dto.lastCheckedAt),
    lastEvaluatedAt: time(dto.lastEvaluatedAt),
    healthChecks: list(dto.healthChecks, healthCheck, true),
    metrics: list(dto.metrics, metric),
  };
}

// Only the API adapter knows the wire format in contracts/openapi.yaml.
export function mapSnapshotDto(value: unknown): MonitorSnapshot {
  const dto = record(value);
  const scope = record(dto.scope);
  return {
    services: list(dto.services, service),
    appliedFilters: {
      healthCheckType: choice(scope.healthType, 'all', 'startup', 'readiness', 'liveness'),
      metricCriticality: choice(scope.criticality, 'all', 'amber', 'red'),
    },
    refreshedAt: new Date().toISOString(),
  };
}

export class HttpMonitorApi implements MonitorDataSource {
  private readonly baseUrl: string;
  private readonly fetchFn: typeof fetch;

  constructor(baseUrl = '/api', fetchFn: typeof fetch = fetch.bind(globalThis)) {
    this.baseUrl = baseUrl.replace(/\/+$/, '');
    this.fetchFn = fetchFn;
  }

  async getSnapshot(filters: MonitorFilters, signal?: AbortSignal): Promise<MonitorSnapshot> {
    const params = new URLSearchParams({
      healthType: filters.healthCheckType,
      criticality: filters.metricCriticality,
    });
    const url = `${this.baseUrl}/v1/services?${params.toString()}`;

    let response: Response;
    try {
      response = await this.fetchFn(url, {
        method: 'GET',
        headers: {
          Accept: 'application/json',
        },
        signal,
      });
    } catch (error) {
      if (error instanceof DOMException && error.name === 'AbortError') {
        throw error;
      }
      throw new MonitorApiError(
        error instanceof Error ? error.message : 'Network error while fetching monitor status.',
        'NETWORK_ERROR',
      );
    }

    if (!response.ok) {
      const body = await response.json().catch(() => null);
      const message = (response.status === 400 || response.status === 500) &&
        typeof body?.message === 'string' && body.message.trim() ? body.message : `Monitor API returned HTTP ${response.status}`;
      throw new MonitorApiError(message, 'HTTP_ERROR', response.status);
    }

    let payload: unknown;
    try {
      payload = await response.json();
    } catch {
      throw new MonitorApiError('Failed to parse Monitor API JSON response.', 'INVALID_RESPONSE');
    }

    return mapSnapshotDto(payload);
  }
}

export function createMonitorApi(): MonitorDataSource {
  const mocks = import.meta.env.VITE_USE_MOCKS;
  if (mocks === 'true' || (mocks === undefined && import.meta.env.DEV)) {
    return new MockMonitorApi();
  }
  return new HttpMonitorApi(import.meta.env.VITE_API_BASE_URL || '/api');
}
