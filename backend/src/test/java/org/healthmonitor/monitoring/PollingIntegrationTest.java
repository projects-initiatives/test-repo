package org.healthmonitor.monitoring;

import com.sun.net.httpserver.HttpServer;
import org.healthmonitor.model.enums.*;
import org.junit.jupiter.api.Test;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.jupiter.api.Assertions.*;
import static org.healthmonitor.monitoring.MonitorConfig.*;

class PollingIntegrationTest {
    @Test void independentIntervalsTimeoutAndHttpStatus() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        var executor = Executors.newCachedThreadPool();
        server.setExecutor(executor);
        var fastCalls = new AtomicInteger();
        var slowCalls = new AtomicInteger();
        server.createContext("/up", ex -> { fastCalls.incrementAndGet(); reply(ex,200,"{\"status\":\"UP\"}"); });
        server.createContext("/down", ex -> reply(ex,503,"{\"status\":\"DOWN\"}"));
        server.createContext("/contradictory", ex -> reply(ex,503,"{\"status\":\"UP\"}"));
        server.createContext("/slow", ex -> { slowCalls.incrementAndGet(); try { Thread.sleep(4000); reply(ex,200,"{\"status\":\"UP\"}"); } catch (Exception ignored) { ex.close(); } });
        server.start();
        var monitor = new MonitoringService();
        try {
            var base = URI.create("http://127.0.0.1:"+server.getAddress().getPort());
            var connection = new Connection(1,true,Map.of());
            monitor.initialize(new MonitorConfig(List.of(service("slow",base,3,connection,"/slow"),service("fast",base,1,connection,"/up"),service("down",base,20,connection,"/down"),service("bad",base,20,connection,"/contradictory"))));
            await(() -> fastCalls.get() >= 3 && monitor.getSnapshots(SnapshotEvaluator.ALL).stream().allMatch(s -> s.lastEvaluatedAt()!=null));
            var values = monitor.getSnapshots(SnapshotEvaluator.ALL);
            assertEquals(ServiceStatus.RED,values.get(0).status());
            assertEquals(ErrorType.TIMEOUT,values.get(0).healthChecks().getFirst().error().type());
            assertEquals(ServiceStatus.GREEN,values.get(1).status());
            assertEquals(HealthOutcome.DOWN,values.get(2).healthChecks().getFirst().outcome());
            assertEquals(503,values.get(2).healthChecks().getFirst().httpStatus());
            assertEquals(ErrorType.INVALID_RESPONSE,values.get(3).healthChecks().getFirst().error().type());
            assertTrue(fastCalls.get() > slowCalls.get());
        } finally { monitor.stop(); server.stop(0); executor.shutdownNow(); }
    }
    private static Service service(String id, URI uri,long interval,Connection c,String endpoint) {
        return new Service(id,id,uri,interval,c,List.of(new Health(HealthType.LIVENESS,endpoint)),List.of());
    }
    private static void reply(com.sun.net.httpserver.HttpExchange ex,int code,String body) throws java.io.IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8); ex.sendResponseHeaders(code,bytes.length);
        try(var out=ex.getResponseBody()){out.write(bytes);} finally {ex.close();}
    }
    private static void await(java.util.function.BooleanSupplier ready) throws InterruptedException {
        long end = System.nanoTime()+Duration.ofSeconds(10).toNanos();
        while(!ready.getAsBoolean() && System.nanoTime()<end) Thread.sleep(20);
        assertTrue(ready.getAsBoolean(),"Polling did not finish in time");
    }
}
