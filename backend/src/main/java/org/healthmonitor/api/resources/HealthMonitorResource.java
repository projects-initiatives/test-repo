package org.healthmonitor.api.resources;


import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

@Path("/")
public class HealthMonitorResource {

    @GET
    @Produces(MediaType.TEXT_PLAIN)
    public String start(){
        return "running";
    }
}
