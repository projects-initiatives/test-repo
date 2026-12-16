package org.healthmonitor.api;

import org.healthmonitor.model.Scope;
import org.healthmonitor.model.ServiceSnapshot;

import java.util.List;
import java.util.Objects;

public record ServicesResponse(Scope scope, List<ServiceSnapshot> services) {
    public ServicesResponse {
        Objects.requireNonNull(scope, "scope");
        services = List.copyOf(services);
    }
}
