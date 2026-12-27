import { LitElement, html } from 'lit';
import { customElement, state } from 'lit/decorators.js';
import { createMonitorApi, MonitorApiError } from '../api/monitor-api';
import { DEFAULT_MONITOR_FILTERS, type MonitorFilters, type MonitorSnapshot } from '../models/monitor';
import { monitorHeader, serviceList } from './dashboard';
import { dashboardStyles } from './dashboard-styles';

const REQUEST_TIMEOUT_MS = 10_000;
const REFRESH_MS = 30_000;

@customElement('monitor-app')
export class MonitorApp extends LitElement {
  static styles = dashboardStyles;
  dataSource = createMonitorApi();

  @state() private snapshot?: MonitorSnapshot;
  @state() private filters: MonitorFilters = DEFAULT_MONITOR_FILTERS;
  @state() private selectedId?: string;
  @state() private loading = false;
  @state() private failure = '';

  private request?: AbortController;
  private timer?: number;

  connectedCallback() {
    super.connectedCallback();
    void this.refresh();
  }

  disconnectedCallback() {
    window.clearTimeout(this.timer);
    this.request?.abort();
    super.disconnectedCallback();
  }

  private finishRefresh(failure = '') {
    window.clearTimeout(this.timer);
    this.request = undefined;
    this.loading = false;
    this.failure = failure;
    if (failure && this.snapshot) this.filters = this.snapshot.appliedFilters;
    this.timer = window.setTimeout(this.refresh, REFRESH_MS);
  }

  private refresh = async (changes: Partial<MonitorFilters> = {}) => {
    const filters = { ...this.filters, ...changes };
    window.clearTimeout(this.timer);
    this.request?.abort();
    const request = new AbortController();
    this.request = request;
    this.filters = filters;
    this.loading = true;
    this.failure = '';
    // A single timer alternates between the request deadline and the next refresh.
    this.timer = window.setTimeout(() => {
      request.abort();
      this.finishRefresh(`Request timed out after ${REQUEST_TIMEOUT_MS / 1000} seconds.`);
    }, REQUEST_TIMEOUT_MS);
    try {
      const snapshot = await this.dataSource.getSnapshot(filters, request.signal);
      if (request.signal.aborted) return;
      this.snapshot = snapshot;
      this.filters = snapshot.appliedFilters;
      if (!snapshot.services.some(service => service.id === this.selectedId)) {
        this.selectedId = undefined;
      }
      this.finishRefresh();
    } catch (error) {
      if (request.signal.aborted) return;
      this.finishRefresh(error instanceof MonitorApiError && error.code === 'HTTP_ERROR'
        ? error.message : 'Could not refresh services.');
    }
  };

  render() {
    const services = this.snapshot?.services;
    return html`
      <main>
        ${monitorHeader(this.snapshot, this.filters, this.loading, this.refresh, REFRESH_MS / 1000)}
        ${this.failure ? html`<p role="alert">${this.failure}
          ${services ? 'Showing the last successful results.' : ''} Try Refresh now.</p>` : ''}
        <section aria-label="Monitored services" aria-busy=${this.loading}>
          ${services?.length ? serviceList(services, this.selectedId, id => this.selectedId = this.selectedId === id ? undefined : id)
            : this.loading ? html`<p role="status">Loading services…</p>`
            : services ? html`<p>No services configured.</p>` : ''}
        </section>
      </main>
    `;
  }
}

declare global {
  interface HTMLElementTagNameMap {
    'monitor-app': MonitorApp;
  }
}
