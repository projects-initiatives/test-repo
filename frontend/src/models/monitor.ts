/**
 * Frontend domain models aligned with Health Monitor v5 requirements
 * (CFG-01..CFG-06, EVAL-01..EVAL-09, UX-01..UX-07).
 *
 * UI components depend only on these types so that any changes to the
 * backend REST contract remain isolated in `src/api/monitor-api.ts`.
 */

export type ServiceStatus = 'GREEN' | 'AMBER' | 'RED';

export type HealthCheckType = 'startup' | 'readiness' | 'liveness';

export type HealthCheckFilter = 'all' | HealthCheckType;

export type MetricCriticality = 'amber' | 'red';

export type MetricCriticalityFilter = 'all' | MetricCriticality;

export type HealthCheckOutcome =
  | 'UP'
  | 'DOWN'
  | 'UNREACHABLE'
  | 'TIMED_OUT'
  | 'INVALID_RESPONSE';

export type MetricType = 'Counter' | 'Gauge';

export type ThresholdOperator = '>=' | '>' | '<=' | '<';

export type MetricEvaluationState = 'OK' | 'AMBER' | 'RED';

export interface MonitorFilters {
  healthCheckType: HealthCheckFilter;
  metricCriticality: MetricCriticalityFilter;
}

export const DEFAULT_MONITOR_FILTERS: Readonly<MonitorFilters> = {
  healthCheckType: 'all',
  metricCriticality: 'all',
};

export interface HealthCheckResult {
  type: HealthCheckType;
  endpoint: string;
  outcome: HealthCheckOutcome;
  lastCheckedAt: string;
  durationMs: number | null;
  error: string | null;
}

export interface MetricThreshold {
  operator: ThresholdOperator;
  value: number;
  unit?: string | null;
  window?: string | null;
  formatted?: string;
}

export interface WatchedMetricResult {
  name: string;
  endpoint?: string;
  type: MetricType;
  value: number | null;
  unit: string | null;
  formattedValue?: string;
  threshold: MetricThreshold;
  criticality: MetricCriticality;
  state: MetricEvaluationState;
  lastSampledAt: string;
  error?: string | null;
}

export interface MonitoredService {
  id: string;
  name: string;
  baseUrl: string;
  port?: number | null;
  pollingInterval: string;
  status: ServiceStatus;
  summaryReason: string;
  statusExplanation: string;
  lastEvaluatedAt: string;
  healthChecks: HealthCheckResult[];
  metrics: WatchedMetricResult[];
}

export interface MonitorSnapshot {
  services: MonitoredService[];
  appliedFilters: MonitorFilters;
  refreshedAt: string;
}

export interface MonitorDataSource {
  getSnapshot(filters: MonitorFilters, signal?: AbortSignal): Promise<MonitorSnapshot>;
}
