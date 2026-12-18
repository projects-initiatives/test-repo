package org.healthmonitor.monitoring;

import jakarta.enterprise.context.ApplicationScoped;
import org.healthmonitor.model.Scope;
import org.healthmonitor.model.ServiceSnapshot;
import org.healthmonitor.model.contract.MonitoringDataProvider;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;


@ApplicationScoped
public class MonitoringService
        implements MonitoringDataProvider {

    private final Map<String, ServiceSnapshot> snapshots =
            new ConcurrentHashMap<>();

    @Override
    public List<ServiceSnapshot> getSnapshots(Scope scope) {

        return List.copyOf(snapshots.values());
    }

    // Configuration
    // Scheduled polling
    // Snapshot updates
}
