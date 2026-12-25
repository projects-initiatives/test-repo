import { html } from 'lit';
import { repeat } from 'lit/directives/repeat.js';
import type { MonitoredService, MonitorFilters, MonitorSnapshot } from '../models/monitor';
import { serviceDetails, statusIndicator, timestamp } from './service-details';

const checks = { all: 'All checks', startup: 'Startup', readiness: 'Readiness', liveness: 'Liveness' };
const metrics = { all: 'All status criticalities', amber: 'Amber', red: 'Red' };

export function monitorHeader(snapshot: MonitorSnapshot | undefined, filters: MonitorFilters,
  loading: boolean, refresh: (filters?: Partial<MonitorFilters>) => void, refreshSeconds = 30) {
  const count = snapshot?.services.length;
  const scope = snapshot?.appliedFilters;
  function select(key: keyof MonitorFilters, label: string, options: Record<string, string>) {
    return html`<select aria-label=${label} @change=${(event: Event) =>
      refresh({ [key]: (event.target as HTMLSelectElement).value })}>
      ${Object.entries(options).map(([value, name]) =>
        html`<option value=${value} .selected=${value === filters[key]}>${name}</option>`)}
    </select>`;
  }
  return html`
    <header>
      <div>
        <h1>Health Monitor</h1>
        ${snapshot ? html`<div class="muted">${count} service${count === 1 ? '' : 's'}
          · Last refreshed ${timestamp(snapshot.refreshedAt)} · Auto-refresh ${refreshSeconds}s</div>` : ''}
      </div>
      <div class="controls">
        ${select('healthCheckType', 'Health check type', checks)}
        ${select('metricCriticality', 'Metric status criticality', metrics)}
        <button class="refresh" ?disabled=${loading} @click=${() => refresh()}>
          <span aria-hidden="true">↻</span> ${loading ? 'Refreshing…' : 'Refresh now'}
        </button>
      </div>
    </header>
    ${scope ? html`<div class="scope" role="status"><strong>Services</strong>
      <span>Active scope · ${checks[scope.healthCheckType]} · ${metrics[scope.metricCriticality]}</span>
    </div>` : ''}
  `;
}

export function serviceList(services: MonitoredService[], selectedId: string | undefined,
  select: (id: string) => void) {
  return repeat(services, service => service.id, service => {
    const selected = service.id === selectedId;
    return html`
      <button class="service" aria-expanded=${selected} @click=${() => select(service.id)}>
        <strong>${service.name}</strong>
        ${statusIndicator(service.status)}
        <span class="muted">${service.summaryReason}</span>
        <span class="muted">Last checked ${timestamp(service.lastCheckedAt)}</span>
      </button>
      ${selected ? serviceDetails(service) : ''}
    `;
  });
}
