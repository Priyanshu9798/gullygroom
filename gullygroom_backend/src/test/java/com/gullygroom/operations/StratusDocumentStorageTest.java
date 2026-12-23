package com.gullygroom.operations;

import static org.assertj.core.api.Assertions.*;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

class StratusDocumentStorageTest {
    private StratusDocumentStorage storage(HttpServer server) {
        var s=new StratusDocumentStorage(new ObjectMapper(),Clock.systemUTC());
        String base="http://127.0.0.1:"+server.getAddress().getPort();
        s.enabled=true; s.bucketUrl=base+"/bucket"; s.bucket="bucket"; s.project="project";
        s.organization="org"; s.environment="Development"; s.api=base; s.tokenUrl=base+"/token";
        s.clientId="id"; s.clientSecret="secret"; s.refreshToken="refresh"; return s;
    }
    @Test void encryptedDocumentUploadDownloadRoundTrip() throws Exception {
        var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        var object=new java.util.concurrent.atomic.AtomicReference<byte[]>();
        var uploadHeaders=new java.util.concurrent.atomic.AtomicReference<com.sun.net.httpserver.Headers>();
        server.createContext("/token",x->{byte[] b="{\"access_token\":\"t\",\"expires_in\":3600}".getBytes(StandardCharsets.UTF_8); x.sendResponseHeaders(200,b.length);x.getResponseBody().write(b);x.close();});
        server.createContext("/bucket/gg_doc_00000000-0000-0000-0000-000000000001.bin",x->{
            if(x.getRequestMethod().equals("PUT")) { uploadHeaders.set(x.getRequestHeaders()); object.set(x.getRequestBody().readAllBytes()); x.sendResponseHeaders(200,-1); }
            else { byte[] b=object.get(); if(b==null)x.sendResponseHeaders(404,-1);else{x.sendResponseHeaders(200,b.length);x.getResponseBody().write(b);} }
            x.close();
        }); server.start();
        try {
            var storage=storage(server); var vault=new DocumentVault(Optional.empty(),Optional.of(storage));
            vault.enabled=true; vault.key=Base64.getEncoder().encodeToString(new byte[32]);
            String id="gg_doc_00000000-0000-0000-0000-000000000001.bin"; byte[] plain="synthetic PDF bytes".getBytes(StandardCharsets.UTF_8);
            assertThat(vault.put(id,plain)).isEqualTo(1); assertThat(object.get()).isNotEqualTo(plain);
            assertThat(vault.read(id,1)).isEqualTo(plain);
            assertThat(uploadHeaders.get()).isNotNull();
            assertThat(uploadHeaders.get().getFirst("Authorization")).isEqualTo("Zoho-oauthtoken t");
            assertThat(uploadHeaders.get().getFirst("compress")).isEqualTo("false");
            assertThat(uploadHeaders.get().getFirst("Cache-Control")).isEqualTo("no-store");
            assertThat(uploadHeaders.get().getFirst("Content-Type")).isEqualTo("application/octet-stream");
        } finally { server.stop(0); }
    }
    @Test void tokenIsCachedAndRefreshesOnceAfter401() throws Exception {
        var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        var tokenCalls=new AtomicInteger(); var objectCalls=new AtomicInteger();
        server.createContext("/token",x->{ tokenCalls.incrementAndGet(); byte[] b="{\"access_token\":\"t\",\"expires_in\":3600}".getBytes(StandardCharsets.UTF_8); x.sendResponseHeaders(200,b.length); x.getResponseBody().write(b); x.close(); });
        server.createContext("/bucket/gg_doc_00000000-0000-0000-0000-000000000001.bin",x->{
            int n=objectCalls.incrementAndGet(); byte[] b=new byte[40];
            x.sendResponseHeaders(n==1?401:200,n==1?-1:b.length); if(n>1)x.getResponseBody().write(b); x.close();
        });
        server.start(); try {
            var s=storage(server); String id="gg_doc_00000000-0000-0000-0000-000000000001.bin";
            assertThat(s.read(id,1)).hasSize(40);
            assertThat(tokenCalls).hasValue(2); assertThat(objectCalls).hasValue(2);
            assertThat(s.read(id,1)).hasSize(40); assertThat(tokenCalls).hasValue(2);
        } finally { server.stop(0); }
    }
    @Test void putRetries401WithRefreshedAuthorizationAndRequiredHeaders() throws Exception {
        var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        var tokens=new AtomicInteger(); var attempts=new AtomicInteger();
        var observed=Collections.synchronizedList(new ArrayList<List<String>>());
        server.createContext("/token",x->{int n=tokens.incrementAndGet();byte[] b=("{\"access_token\":\"t"+n+"\",\"expires_in\":3600}").getBytes(StandardCharsets.UTF_8);x.sendResponseHeaders(200,b.length);x.getResponseBody().write(b);x.close();});
        server.createContext("/bucket/gg_doc_00000000-0000-0000-0000-000000000001.bin",x->{
            byte[] body=x.getRequestBody().readAllBytes();
            observed.add(List.of(x.getRequestMethod(),x.getRequestHeaders().getFirst("Authorization"),
                x.getRequestHeaders().getFirst("Content-Type"),x.getRequestHeaders().getFirst("compress"),
                x.getRequestHeaders().getFirst("Cache-Control"),Integer.toString(body.length)));
            int n=attempts.incrementAndGet();
            if(n==1)x.sendResponseHeaders(401,-1);
            else {byte[] response="{\"public_id\":\"gg_doc_00000000-0000-0000-0000-000000000001.bin\",\"bytes\":40,\"type\":\"authenticated\",\"resource_type\":\"raw\",\"version\":1}".getBytes(StandardCharsets.UTF_8);x.sendResponseHeaders(200,response.length);x.getResponseBody().write(response);}
            x.close();
        }); server.start();
        try {
            var s=storage(server);String id="gg_doc_00000000-0000-0000-0000-000000000001.bin";
            assertThat(s.put(id,new byte[40])).isEqualTo(1);
            assertThat(observed).containsExactly(
                List.of("PUT","Zoho-oauthtoken t1","application/octet-stream","false","no-store","40"),
                List.of("PUT","Zoho-oauthtoken t2","application/octet-stream","false","no-store","40"));
            assertThat(tokens).hasValue(2);assertThat(attempts).hasValue(2);
        } finally {server.stop(0);}
    }
    @Test void tokenFailureFailsClosedWithoutLoggingSecrets() throws Exception {
        var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/token",x->{x.sendResponseHeaders(401,-1);x.close();}); server.start();
        try { assertThatThrownBy(()->storage(server).read("gg_doc_00000000-0000-0000-0000-000000000001.bin",1))
            .isInstanceOf(RuntimeException.class).hasMessageNotContaining("secret").hasMessageNotContaining("refresh"); }
        finally { server.stop(0); }
    }
    @Test void deleteUsesVerifiedContractAndRequiresLater404() throws Exception {
        var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        var state=new AtomicInteger(0); var deleteCount=new AtomicInteger();
        var request=new java.util.concurrent.atomic.AtomicReference<List<String>>();
        server.createContext("/token",x->{byte[] b="{\"access_token\":\"t\",\"expires_in\":3600}".getBytes(StandardCharsets.UTF_8);x.sendResponseHeaders(200,b.length);x.getResponseBody().write(b);x.close();});
        server.createContext("/baas/v1/project/project/bucket/object",x->{
            request.set(List.of(x.getRequestMethod(),x.getRequestURI().toString(),
                x.getRequestHeaders().getFirst("Authorization"),x.getRequestHeaders().getFirst("CATALYST-ORG"),
                x.getRequestHeaders().getFirst("environment"),new String(x.getRequestBody().readAllBytes(),StandardCharsets.UTF_8)));
            deleteCount.incrementAndGet();state.set(1);byte[] b="{\"status\":\"success\"}".getBytes(StandardCharsets.UTF_8);
            x.sendResponseHeaders(200,b.length);x.getResponseBody().write(b);x.close();
        });
        server.createContext("/bucket/gg_doc_00000000-0000-0000-0000-000000000001.bin",x->{
            if(state.get()==2)x.sendResponseHeaders(404,-1);else{x.sendResponseHeaders(200,1);x.getResponseBody().write(1);}x.close();
        }); server.start();
        try {
            var s=storage(server);String id="gg_doc_00000000-0000-0000-0000-000000000001.bin";
            s.delete(id); assertThat(deleteCount).hasValue(1);
            assertThat(request.get()).containsExactly("PUT","/baas/v1/project/project/bucket/object?bucket_name=bucket",
                "Zoho-oauthtoken t","org","Development","{\"objects\":[{\"key\":\"gg_doc_00000000-0000-0000-0000-000000000001.bin\"}]}");
            assertThat(s.exists(id,1)).isTrue();
            state.set(2); assertThat(s.exists(id,1)).isFalse();
        } finally {server.stop(0);}
    }
    @Test void providerDenialRateLimitAndServerErrorsFailForDurableRetry() throws Exception {
        for(int status:List.of(403,429,503)) {
            var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
            server.createContext("/token",x->{byte[] b="{\"access_token\":\"t\",\"expires_in\":3600}".getBytes(StandardCharsets.UTF_8);x.sendResponseHeaders(200,b.length);x.getResponseBody().write(b);x.close();});
            server.createContext("/bucket/gg_doc_00000000-0000-0000-0000-000000000001.bin",x->{x.sendResponseHeaders(status,-1);x.close();});server.start();
            try { assertThatThrownBy(()->storage(server).exists("gg_doc_00000000-0000-0000-0000-000000000001.bin",1)).isInstanceOf(RuntimeException.class); }
            finally {server.stop(0);}
        }
    }
    @Test void oversizedUnknownLengthResponseIsRejectedWhileStreaming() throws Exception {
        var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/token",x->{byte[] b="{\"access_token\":\"t\",\"expires_in\":3600}".getBytes(StandardCharsets.UTF_8);x.sendResponseHeaders(200,b.length);x.getResponseBody().write(b);x.close();});
        server.createContext("/bucket/gg_doc_00000000-0000-0000-0000-000000000001.bin",x->{x.sendResponseHeaders(200,0);x.getResponseBody().write(new byte[5_000_029]);x.close();});server.start();
        try { assertThatThrownBy(()->storage(server).read("gg_doc_00000000-0000-0000-0000-000000000001.bin",1)).isInstanceOf(RuntimeException.class); }
        finally {server.stop(0);}
    }
    @Test void oversizedOAuthResponseIsRejectedWhileStreaming() throws Exception {
        var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/token",x->{x.sendResponseHeaders(200,0);x.getResponseBody().write(new byte[65537]);x.close();});server.start();
        try { assertThatThrownBy(()->storage(server).read("gg_doc_00000000-0000-0000-0000-000000000001.bin",1)).isInstanceOf(RuntimeException.class); }
        finally {server.stop(0);}
    }
}
