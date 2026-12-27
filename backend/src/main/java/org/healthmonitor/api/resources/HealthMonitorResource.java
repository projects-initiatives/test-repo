package org.healthmonitor.api.resources;

import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;
import org.healthmonitor.api.ApiError;
import org.healthmonitor.api.ServicesResponse;
import org.healthmonitor.model.Scope;
import org.healthmonitor.model.contract.MonitoringDataProvider;
import org.healthmonitor.model.enums.CriticalityScope;
import org.healthmonitor.model.enums.HealthScope;

import java.util.List;
import java.util.Locale;
import java.util.Set;

@Path("/api/v1/services")
public class HealthMonitorResource {

    @Inject
    MonitoringDataProvider monitoringDataProvider;

    @GET
    @Produces(MediaType.APPLICATION_JSON)
    public Response getServices(@Context UriInfo uriInfo) {
        var query = uriInfo.getQueryParameters();
        if (!Set.of("healthType", "criticality").containsAll(query.keySet())) {
            return badRequest("Unknown query parameter");
        }

        var healthType = parseFilter(query.get("healthType"), HealthScope.ALL);
        if (healthType == null) {
            return badRequest("Invalid healthType");
        }
        var criticality = parseFilter(query.get("criticality"), CriticalityScope.ALL);
        if (criticality == null) {
            return badRequest("Invalid criticality");
        }

        var scope = new Scope(healthType, criticality);
        try {
            var response = new ServicesResponse(scope, monitoringDataProvider.getSnapshots(scope));
            return Response.ok(response).build();
        } catch (RuntimeException e) {
            return Response.serverError().entity(new ApiError("Unable to retrieve services")).build();
        }
    }

    private static <E extends Enum<E>> E parseFilter(List<String> values, E defaultValue) {
        if (values == null) {
            return defaultValue;
        }
        if (values.size() == 1) {
            for (E option : defaultValue.getDeclaringClass().getEnumConstants()) {
                if (option.name().toLowerCase(Locale.ROOT).equals(values.getFirst())) {
                    return option;
                }
            }
        }
        return null;
    }

    private static Response badRequest(String message) {
        return Response.status(Response.Status.BAD_REQUEST).entity(new ApiError(message)).build();
    }
}
