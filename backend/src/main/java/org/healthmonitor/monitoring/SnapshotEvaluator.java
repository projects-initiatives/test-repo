package org.healthmonitor.monitoring;

import org.healthmonitor.model.*;
import org.healthmonitor.model.enums.*;
import java.util.*;

final class SnapshotEvaluator {
    static final Scope ALL = new Scope(HealthScope.ALL, CriticalityScope.ALL);
    private SnapshotEvaluator() {}

    static ServiceSnapshot project(ServiceSnapshot source, Scope scope) {
        Objects.requireNonNull(scope, "scope");
        var checks = source.healthChecks().stream().map(h -> new HealthCheckResult(h.type(), h.endpoint(), h.outcome(), h.httpStatus(), h.checkedAt(), h.durationMs(), h.error(), scope.healthType() == HealthScope.ALL || scope.healthType().name().equals(h.type().name()))).toList();
        var metrics = source.metrics().stream().map(m -> new MetricResult(m.id(), m.name(), m.endpoint(), m.type(), m.value(), m.unit(), m.criticalityMetric(), m.thresholds(), m.result(), m.sampledAt(), m.durationMs(), m.error(), scope.criticality() == CriticalityScope.ALL || scope.criticality().name().equals(m.criticalityMetric().name()))).toList();
        var includedChecks = checks.stream().filter(HealthCheckResult::includedInScope).toList();
        var includedMetrics = metrics.stream().filter(MetricResult::includedInScope).toList();
        List<String> red = new ArrayList<>(), amber = new ArrayList<>();
        for (var h : includedChecks) if (h.outcome() == HealthOutcome.DOWN || h.outcome() == HealthOutcome.ERROR) red.add(h.type() + " " + h.endpoint() + " (" + (h.error() == null ? "DOWN" : h.error().type()) + ")");
        for (var m : includedMetrics) {
            if (m.result() == MetricOutcome.RED) red.add(m.name() + " [" + m.id() + "] breached its red threshold");
            if (m.result() == MetricOutcome.AMBER) amber.add(m.name() + " [" + m.id() + "] breached its amber threshold");
        }
        boolean pending = includedChecks.stream().anyMatch(h -> h.outcome() == HealthOutcome.PENDING) || includedMetrics.stream().anyMatch(m -> m.result() == MetricOutcome.PENDING);
        boolean missing = includedMetrics.stream().anyMatch(m -> m.result() == MetricOutcome.ERROR);
        ServiceStatus status = null;
        String reason;
        if (!red.isEmpty()) { status = ServiceStatus.RED; reason = "Red condition: " + String.join("; ", red) + "."; }
        else if (includedChecks.isEmpty() && includedMetrics.isEmpty()) reason = "No signals are included in the selected scope.";
        else if (pending || missing) reason = pending && missing ? "Waiting for initial results and missing metric samples." : pending ? "Waiting for initial check or metric results." : "One or more selected metric samples are unavailable.";
        else if (!amber.isEmpty()) { status = ServiceStatus.AMBER; reason = String.join("; ", amber) + "."; }
        else { status = ServiceStatus.GREEN; reason = "All included health checks and metrics are healthy."; }
        return new ServiceSnapshot(source.id(), source.name(), source.baseUrl(), source.intervalSeconds(), status, reason, source.lastCheckedAt(), source.lastEvaluatedAt(), checks, metrics);
    }

    static boolean breached(Threshold t, double value) {
        return switch (t.operator()) {
            case GT -> value > t.value(); case GTE -> value >= t.value();
            case LT -> value < t.value(); case LTE -> value <= t.value();
        };
    }
}
