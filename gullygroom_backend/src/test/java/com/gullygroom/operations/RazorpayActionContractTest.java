package com.gullygroom.operations;

import static org.junit.jupiter.api.Assertions.*;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

class RazorpayActionContractTest {
    @Test
    void routeAndDisputeRequestsUseDocumentedMethodsPathsAndPayloads() throws Exception {
        var requests=new ArrayList<String>();
        var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/v1/",exchange->{
            String body=new String(exchange.getRequestBody().readAllBytes(),StandardCharsets.UTF_8);
            requests.add(exchange.getRequestMethod()+" "+exchange.getRequestURI().getPath()+" "+body);
            String response=exchange.getRequestURI().getPath().contains("transfers")
                ? "{\"items\":[{\"id\":\"trf_1234567890\",\"recipient\":\"acc_1234567890\",\"amount\":1200}]}"
                : exchange.getRequestURI().getPath().endsWith("accept")
                    ? "{\"id\":\"disp_1234567890\",\"status\":\"lost\"}"
                    : "{\"id\":\"disp_1234567890\",\"status\":\"open\"}";
            byte[] bytes=response.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type","application/json");
            exchange.sendResponseHeaders(200,bytes.length);
            try(var output=exchange.getResponseBody()){output.write(bytes);}
        });
        server.createContext("/v2/",exchange->{
            requests.add(exchange.getRequestMethod()+" "+exchange.getRequestURI().getPath()+" ");
            byte[] bytes="{\"id\":\"acc_1234567890\",\"type\":\"route\",\"status\":\"activated\"}"
                .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type","application/json");
            exchange.sendResponseHeaders(200,bytes.length);
            try(var output=exchange.getResponseBody()){output.write(bytes);}
        });
        server.start();
        try {
            var gateway=new RazorpayGateway() {
                @Override RestClient client() { return RestClient.builder()
                    .baseUrl("http://127.0.0.1:"+server.getAddress().getPort()+"/v1").build(); }
                @Override RestClient clientV2() { return RestClient.builder()
                    .baseUrl("http://127.0.0.1:"+server.getAddress().getPort()+"/v2").build(); }
            };
            assertEquals(1,gateway.transfers("pay_1234567890").size());
            gateway.transferFromPayment("pay_1234567890","acc_1234567890",1200);
            gateway.dispute("disp_1234567890");
            gateway.contestDispute("disp_1234567890",Map.of("action","submit","summary","Completed service",
                "billing_proof",List.of("doc_1234567890")));
            gateway.acceptDispute("disp_1234567890");
            gateway.linkedAccount("acc_1234567890");
            assertEquals("GET /v1/payments/pay_1234567890/transfers ",requests.get(0));
            assertTrue(requests.get(1).startsWith("POST /v1/payments/pay_1234567890/transfers "));
            assertTrue(requests.get(1).contains("\"account\":\"acc_1234567890\""));
            assertTrue(requests.get(1).contains("\"currency\":\"INR\""));
            assertTrue(requests.get(1).contains("\"amount\":1200"));
            assertEquals("GET /v1/disputes/disp_1234567890 ",requests.get(2));
            assertTrue(requests.get(3).startsWith("PATCH /v1/disputes/disp_1234567890/contest "));
            assertTrue(requests.get(3).contains("\"action\":\"submit\""));
            assertTrue(requests.get(3).contains("\"billing_proof\":[\"doc_1234567890\"]"));
            assertEquals("POST /v1/disputes/disp_1234567890/accept ",requests.get(4));
            assertEquals("GET /v2/accounts/acc_1234567890 ",requests.get(5));
        } finally { server.stop(0); }
    }
}
