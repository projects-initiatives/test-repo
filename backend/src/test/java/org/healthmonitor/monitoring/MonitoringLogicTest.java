package org.healthmonitor.monitoring;

import org.healthmonitor.model.*;
import org.healthmonitor.model.enums.*;
import org.junit.jupiter.api.Test;
import java.time.Instant;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class MonitoringLogicTest {
    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");
    private static final Scope ALL = SnapshotEvaluator.ALL;
    private static HealthCheckResult health(HealthOutcome outcome) {
        return new HealthCheckResult(HealthType.READINESS, "/ready", outcome,
                outcome == HealthOutcome.PENDING || outcome == HealthOutcome.ERROR ? null : 200,
                outcome == HealthOutcome.PENDING ? null : NOW, outcome == HealthOutcome.PENDING ? null : 0L,
                outcome == HealthOutcome.ERROR ? new CheckError(ErrorType.TIMEOUT,"Timed out") : null,true);
    }
    private static MetricResult metric(String id, CriticalityMetric c, MetricOutcome outcome) {
        return new MetricResult(id,id,"/metrics",MetricType.GAUGE,
                outcome == MetricOutcome.ERROR || outcome == MetricOutcome.PENDING ? null : 12d,null,c,
                List.of(new Threshold(ThresholdOperator.GTE,10)),outcome,
                outcome == MetricOutcome.PENDING ? null : NOW, outcome == MetricOutcome.PENDING ? null : 0L,
                outcome == MetricOutcome.ERROR ? new CheckError(ErrorType.METRIC_NOT_FOUND,"Missing") : null,true);
    }
    private static ServiceSnapshot view(HealthOutcome h, MetricOutcome a, MetricOutcome r, Scope scope) {
        return SnapshotEvaluator.project(new ServiceSnapshot("s","Service","http://localhost",10,null,"initial",NOW,NOW,
                List.of(health(h)),List.of(metric("amber",CriticalityMetric.AMBER,a),metric("red",CriticalityMetric.RED,r))),scope);
    }
    @Test void priorityAndMissingData() {
        assertEquals(ServiceStatus.GREEN, view(HealthOutcome.UP,MetricOutcome.OK,MetricOutcome.OK,ALL).status());
        assertEquals(ServiceStatus.AMBER, view(HealthOutcome.UP,MetricOutcome.AMBER,MetricOutcome.OK,ALL).status());
        assertEquals(ServiceStatus.RED, view(HealthOutcome.UP,MetricOutcome.AMBER,MetricOutcome.RED,ALL).status());
        assertEquals(ServiceStatus.RED, view(HealthOutcome.ERROR,MetricOutcome.ERROR,MetricOutcome.PENDING,ALL).status());
        assertEquals(ServiceStatus.RED, view(HealthOutcome.PENDING,MetricOutcome.ERROR,MetricOutcome.RED,ALL).status());
        assertNull(view(HealthOutcome.UP,MetricOutcome.AMBER,MetricOutcome.ERROR,ALL).status());
        assertNull(view(HealthOutcome.PENDING,MetricOutcome.OK,MetricOutcome.OK,ALL).status());
    }
    @Test void filtersPreserveExcludedResultsAndTimestamps() {
        var result = view(HealthOutcome.ERROR,MetricOutcome.AMBER,MetricOutcome.OK,new Scope(HealthScope.LIVENESS,CriticalityScope.RED));
        assertEquals(ServiceStatus.GREEN,result.status());
        assertEquals(NOW,result.lastEvaluatedAt());
        assertFalse(result.healthChecks().getFirst().includedInScope());
        assertEquals(HealthOutcome.ERROR,result.healthChecks().getFirst().outcome());
        assertFalse(result.metrics().getFirst().includedInScope());
        assertTrue(result.metrics().getLast().includedInScope());
        assertFalse(result.reason().contains("/ready"));
        assertThrows(UnsupportedOperationException.class, () -> result.metrics().clear());
    }
    @Test void emptyScopeAndMetricOnlyRed() {
        var source = new ServiceSnapshot("s","s","http://localhost",30,null,"initial",null,null,List.of(health(HealthOutcome.UP)),List.of());
        assertNull(SnapshotEvaluator.project(source,new Scope(HealthScope.STARTUP,CriticalityScope.RED)).status());
        assertEquals(ServiceStatus.RED,view(HealthOutcome.UP,MetricOutcome.OK,MetricOutcome.RED,new Scope(HealthScope.STARTUP,CriticalityScope.RED)).status());
    }
    @Test void comparisons() {
        assertTrue(SnapshotEvaluator.breached(new Threshold(ThresholdOperator.GTE,10),10));
        assertTrue(SnapshotEvaluator.breached(new Threshold(ThresholdOperator.LTE,10),10));
        assertFalse(SnapshotEvaluator.breached(new Threshold(ThresholdOperator.GT,10),10));
        assertFalse(SnapshotEvaluator.breached(new Threshold(ThresholdOperator.LT,10),10));
    }
    @Test void longLabelDoesNotExhaustParserStack() throws Exception {
        String sample = "metric{description=\"" + "a".repeat(32_768) + "\",region=\"east\"} 5";
        assertEquals(5d, PrometheusSamples.read(sample, "metric"));
    }
    @Test void exactSamplesAndErrors() throws Exception {
        assertEquals(10.5,PrometheusSamples.read("# TYPE metric gauge\nmetric_other 100\nmetric{label=\"x\"} 1.05e1\n","metric"));
        assertEquals(ErrorType.METRIC_NOT_FOUND,assertThrows(PrometheusSamples.SampleException.class,()->PrometheusSamples.read("metric_other 3","metric")).type);
        assertEquals(ErrorType.AMBIGUOUS_METRIC,assertThrows(PrometheusSamples.SampleException.class,()->PrometheusSamples.read("metric{x=\"1\"} 3\nmetric{x=\"2\"} 4","metric")).type);
        for (String line : List.of("metric NaN","metric +Inf","metric 2 junk","metric{broken} 2","metric{x=\"1\",x=\"2\"} 2"))
            assertEquals(ErrorType.INVALID_RESPONSE,assertThrows(PrometheusSamples.SampleException.class,()->PrometheusSamples.read(line,"metric")).type,line);
    }
}
