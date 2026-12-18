package org.healthmonitor.model.contract;

import org.healthmonitor.model.Scope;
import org.healthmonitor.model.ServiceSnapshot;

import java.util.List;

public interface MonitoringDataProvider {

    /**
     * Returns an immutable view of all configured services and all their signals.
     * Monitoring derives status, reason and inclusion flags for the supplied non-null scope.
     * Reads never poll, update timestamps or mutate the stored snapshots.
     */
    List<ServiceSnapshot> getSnapshots(Scope scope);
}
