import type {
  HealthCheckOutcome,
  HealthCheckResult,
  HealthCheckType,
  MetricCriticality,
  MetricEvaluationState,
  MetricThreshold,
  MetricType,
  MonitorDataSource,
  MonitorFilters,
  MonitorSnapshot,
  MonitoredService,
  ServiceStatus,
  ThresholdOperator,
  WatchedMetricResult,
} from '../models/monitor';
import { MockMonitorApi } from '../mocks/mock-monitor-data';

/**
 * PROVISIONAL REST API CLIENT (DRAFT)
 *
 * The backend REST contract is not yet finalized with the backend team.
 * All endpoint paths, query parameter names, and raw JSON DTO mappings
 * live in this module so UI components stay decoupled from backend DTO changes.
 */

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

export interface ProvisionalHealthCheckDto {
  type: HealthCheckType;
  endpoint: string;
  outcome: HealthCheckOutcome;
  lastCheckedAt: string;
  durationMs?: number | null;
  error?: string | null;
}

export interface ProvisionalMetricThresholdDto {
  operator: ThresholdOperator;
  value: number;
  unit?: string | null;
  window?: string | null;
  formatted?: string;
}

export interface ProvisionalMetricDto {
  name: string;
  endpoint?: string;
  type: MetricType;
  value?: number | null;
  unit?: string | null;
  formattedValue?: string;
  threshold: ProvisionalMetricThresholdDto;
  criticality: MetricCriticality;
  state: MetricEvaluationState;
  lastSampledAt: string;
  error?: string | null;
}

export interface ProvisionalServiceDto {
  id: string;
  name: string;
  baseUrl: string;
  port?: number | null;
  pollingInterval: string;
  status: ServiceStatus;
  summaryReason: string;
  statusExplanation: string;
  lastEvaluatedAt: string;
  healthChecks: ProvisionalHealthCheckDto[];
  metrics: ProvisionalMetricDto[];
}

export interface ProvisionalSnapshotDto {
  services: ProvisionalServiceDto[];
  appliedFilters?: Partial<MonitorFilters>;
  refreshedAt?: string;
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null && !Array.isArray(value);
}

function mapHealthCheckDto(dto: unknown): HealthCheckResult {
  if (!isRecord(dto) || typeof dto.type !== 'string' || typeof dto.endpoint !== 'string') {
    throw new MonitorApiError('Invalid health check item in API response.', 'INVALID_RESPONSE');
  }
  return {
    type: dto.type as HealthCheckType,
    endpoint: dto.endpoint,
    outcome: dto.outcome as HealthCheckOutcome,
    lastCheckedAt: String(dto.lastCheckedAt ?? ''),
    durationMs: typeof dto.durationMs === 'number' ? dto.durationMs : null,
    error: typeof dto.error === 'string' ? dto.error : null,
  };
}

function mapMetricDto(dto: unknown): WatchedMetricResult {
  if (!isRecord(dto) || typeof dto.name !== 'string' || !isRecord(dto.threshold)) {
    throw new MonitorApiError('Invalid metric item in API response.', 'INVALID_RESPONSE');
  }
  const thresholdDto = dto.threshold;
  if (typeof thresholdDto.operator !== 'string' || typeof thresholdDto.value !== 'number') {
    throw new MonitorApiError('Invalid metric threshold in API response.', 'INVALID_RESPONSE');
  }
  const threshold: MetricThreshold = {
    operator: thresholdDto.operator as ThresholdOperator,
    value: thresholdDto.value,
    unit: typeof thresholdDto.unit === 'string' ? thresholdDto.unit : null,
    window: typeof thresholdDto.window === 'string' ? thresholdDto.window : null,
    formatted: typeof thresholdDto.formatted === 'string' ? thresholdDto.formatted : undefined,
  };

  return {
    name: dto.name,
    endpoint: typeof dto.endpoint === 'string' ? dto.endpoint : undefined,
    type: dto.type as MetricType,
    value: typeof dto.value === 'number' ? dto.value : null,
    unit: typeof dto.unit === 'string' ? dto.unit : null,
    formattedValue: typeof dto.formattedValue === 'string' ? dto.formattedValue : undefined,
    threshold,
    criticality: dto.criticality as MetricCriticality,
    state: dto.state as MetricEvaluationState,
    lastSampledAt: String(dto.lastSampledAt ?? ''),
    error: typeof dto.error === 'string' ? dto.error : null,
  };
}

function mapServiceDto(dto: unknown): MonitoredService {
  if (
    !isRecord(dto) ||
    typeof dto.id !== 'string' ||
    typeof dto.name !== 'string' ||
    typeof dto.baseUrl !== 'string' ||
    typeof dto.status !== 'string' ||
    !Array.isArray(dto.healthChecks) ||
    !Array.isArray(dto.metrics)
  ) {
    throw new MonitorApiError('Invalid service item in API response.', 'INVALID_RESPONSE');
  }

  return {
    id: dto.id,
    name: dto.name,
    baseUrl: dto.baseUrl,
    port: typeof dto.port === 'number' ? dto.port : null,
    pollingInterval: String(dto.pollingInterval ?? ''),
    status: dto.status as ServiceStatus,
    summaryReason: String(dto.summaryReason ?? ''),
    statusExplanation: String(dto.statusExplanation ?? ''),
    lastEvaluatedAt: String(dto.lastEvaluatedAt ?? ''),
    healthChecks: dto.healthChecks.map(mapHealthCheckDto),
    metrics: dto.metrics.map(mapMetricDto),
  };
}

export function mapSnapshotDto(
  dto: unknown,
  requestedFilters: MonitorFilters,
): MonitorSnapshot {
  if (!isRecord(dto) || !Array.isArray(dto.services)) {
    throw new MonitorApiError(
      'Invalid monitor snapshot payload: expected an object with a services array.',
      'INVALID_RESPONSE',
    );
  }

  const applied = isRecord(dto.appliedFilters) ? dto.appliedFilters : undefined;

  return {
    services: dto.services.map(mapServiceDto),
    appliedFilters: {
      healthCheckType:
        (applied?.healthCheckType as MonitorFilters['healthCheckType'] | undefined) ??
        requestedFilters.healthCheckType,
      metricCriticality:
        (applied?.metricCriticality as MonitorFilters['metricCriticality'] | undefined) ??
        requestedFilters.metricCriticality,
    },
    refreshedAt:
      typeof dto.refreshedAt === 'string' && dto.refreshedAt.length > 0
        ? dto.refreshedAt
        : new Date().toISOString(),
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
      healthCheckType: filters.healthCheckType,
      metricCriticality: filters.metricCriticality,
    });
    const url = `${this.baseUrl}/services?${params.toString()}`;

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
      throw new MonitorApiError(
        `Monitor API returned HTTP ${response.status}`,
        'HTTP_ERROR',
        response.status,
      );
    }

    let payload: unknown;
    try {
      payload = await response.json();
    } catch {
      throw new MonitorApiError('Failed to parse Monitor API JSON response.', 'INVALID_RESPONSE');
    }

    return mapSnapshotDto(payload, filters);
  }
}

/**
 * Factory for the active MonitorDataSource.
 *
 * Defaults to MockMonitorApi while backend REST endpoints are not yet available.
 * Set `VITE_USE_MOCKS=false` (and optionally `VITE_API_BASE_URL`) to use HttpMonitorApi.
 */
export function createMonitorApi(): MonitorDataSource {
  if (import.meta.env.VITE_USE_MOCKS === 'false') {
    return new HttpMonitorApi(import.meta.env.VITE_API_BASE_URL || '/api');
  }
  return new MockMonitorApi();
}
