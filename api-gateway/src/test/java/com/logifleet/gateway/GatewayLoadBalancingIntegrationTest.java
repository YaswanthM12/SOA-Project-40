package com.logifleet.gateway;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Set;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "eureka.client.enabled=false"
        })
class GatewayLoadBalancingIntegrationTest {

    private static final HttpServer FIRST_INSTANCE = startStub("auth-instance-1");
    private static final HttpServer SECOND_INSTANCE = startStub("auth-instance-2");

    @LocalServerPort
    int gatewayPort;

    @DynamicPropertySource
    static void serviceInstances(DynamicPropertyRegistry registry) {
        registerInstance(registry, 0, "auth-instance-1", FIRST_INSTANCE);
        registerInstance(registry, 1, "auth-instance-2", SECOND_INSTANCE);
    }

    @Test
    void gatewayDistributesRequestsAcrossRegisteredServiceInstances() throws Exception {
        HttpResponse<String> firstResponse = requestProbe();
        HttpResponse<String> secondResponse = requestProbe();

        assertEquals(200, firstResponse.statusCode());
        assertEquals(200, secondResponse.statusCode());
        assertNotEquals(firstResponse.body(), secondResponse.body());
        assertEquals(Set.of("auth-instance-1", "auth-instance-2"),
                Set.of(firstResponse.body(), secondResponse.body()));
    }

    private HttpResponse<String> requestProbe() throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(
                        URI.create("http://localhost:" + gatewayPort + "/auth/load-balancer-probe"))
                .GET()
                .build();
        return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
    }

    private static HttpServer startStub(String responseBody) {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/auth/load-balancer-probe", exchange -> {
                byte[] body = responseBody.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "text/plain");
                exchange.sendResponseHeaders(200, body.length);
                try (var output = exchange.getResponseBody()) {
                    output.write(body);
                }
            });
            server.start();
            return server;
        } catch (IOException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    @AfterAll
    static void stopStubServers() {
        FIRST_INSTANCE.stop(0);
        SECOND_INSTANCE.stop(0);
    }

    private static void registerInstance(
            DynamicPropertyRegistry registry, int index, String instanceId, HttpServer server) {
        String base = "spring.cloud.discovery.client.simple.instances.auth-service[" + index + "].";
        registry.add(base + "instanceId", () -> instanceId);
        registry.add(base + "host", () -> "127.0.0.1");
        registry.add(base + "port", () -> server.getAddress().getPort());
        registry.add(base + "secure", () -> false);
    }
}
