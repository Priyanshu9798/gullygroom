package com.gullygroom.operations;

import com.gullygroom.common.exception.ServiceUnavailableException;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** Server-only Stratus REST adapter. Object bytes are already AES-GCM ciphertext. */
@Component
class StratusDocumentStorage implements PrivateDocumentStorage {
    @Value("${STRATUS_ENABLED:false}") boolean enabled;
    @Value("${STRATUS_BUCKET_URL:}") String bucketUrl;
    @Value("${STRATUS_BUCKET:}") String bucket;
    @Value("${STRATUS_PROJECT_ID:}") String project;
    @Value("${STRATUS_ORG_ID:}") String organization;
    @Value("${STRATUS_ENVIRONMENT:Development}") String environment;
    @Value("${STRATUS_API:https://api.catalyst.zoho.in}") String api;
    @Value("${STRATUS_TOKEN_URL:https://accounts.zoho.in/oauth/v2/token}") String tokenUrl;
    @Value("${STRATUS_CLIENT_ID:}") String clientId;
    @Value("${STRATUS_CLIENT_SECRET:}") String clientSecret;
    @Value("${STRATUS_REFRESH_TOKEN:}") String refreshToken;
    private final ObjectMapper json;
    private final Clock clock;
    private final HttpClient http=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3))
        .followRedirects(HttpClient.Redirect.NEVER).build();
    private String accessToken;
    private Instant tokenExpiry=Instant.EPOCH;

    StratusDocumentStorage(ObjectMapper json, Clock clock) { this.json=json; this.clock=clock; }
    boolean configured() {
        return enabled && validEndpoint(bucketUrl) && validEndpoint(api) && validEndpoint(tokenUrl) &&
            !bucket.isBlank() && !project.isBlank() && !organization.isBlank() &&
            !clientId.isBlank() && !clientSecret.isBlank() && !refreshToken.isBlank();
    }
    public String name() { return "stratus:"+bucket; }
    private static boolean validEndpoint(String value) {
        try {
            URI uri=URI.create(value); String host=uri.getHost();
            return host!=null && ("https".equalsIgnoreCase(uri.getScheme()) ||
                ("http".equalsIgnoreCase(uri.getScheme()) && (host.equals("127.0.0.1") || host.equals("localhost"))));
        }
        catch (RuntimeException ex) { return false; }
    }
    private static ServiceUnavailableException unavailable() { return new ServiceUnavailableException("Document storage unavailable."); }
    private static String key(String id) {
        if(id==null || !id.matches("gg_doc_[0-9a-fA-F-]{36}\\.bin")) throw new IllegalArgumentException("Invalid object key");
        return id;
    }
    private synchronized String token(boolean force) {
        if(!force && accessToken!=null && clock.instant().isBefore(tokenExpiry.minusSeconds(60))) return accessToken;
        try {
            String form="grant_type=refresh_token&client_id="+enc(clientId)+"&client_secret="+enc(clientSecret)+"&refresh_token="+enc(refreshToken);
            HttpRequest req=HttpRequest.newBuilder(URI.create(tokenUrl)).timeout(Duration.ofSeconds(8))
                .header("Content-Type","application/x-www-form-urlencoded").POST(HttpRequest.BodyPublishers.ofString(form)).build();
            HttpResponse<byte[]> response=http.send(req,info->new LimitedBody(65536));
            if(response.statusCode()!=200) throw unavailable();
            JsonNode node=json.readTree(response.body());
            String value=node.path("access_token").asString("");
            long seconds=node.path("expires_in").asLong(0);
            if(value.isBlank() || seconds<60) throw unavailable();
            accessToken=value; tokenExpiry=clock.instant().plusSeconds(seconds); return value;
        } catch(Exception ex) { if(ex instanceof ServiceUnavailableException s) throw s; throw unavailable(); }
    }
    private synchronized String refreshAfterUnauthorized(String rejected) {
        return Objects.equals(accessToken,rejected) ? token(true) : token(false);
    }
    private static String enc(String s) { return URLEncoder.encode(s,StandardCharsets.UTF_8); }
    private HttpResponse<byte[]> call(String method,String url,byte[] body,boolean retry401,int responseLimit) {
        try {
            String usedToken=token(false);
            var builder=HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(12))
                .header("Authorization","Zoho-oauthtoken "+usedToken);
            if("GET".equals(method)) builder.header("Cache-Control","no-cache, no-store").header("Pragma","no-cache");
            if(body==null) builder.method(method,HttpRequest.BodyPublishers.noBody());
            else builder.method(method,HttpRequest.BodyPublishers.ofByteArray(body))
    .header("Content-Type","application/octet-stream")
    .header("compress","false")
    .header("Cache-Control","no-store");
            var response=http.send(builder.build(),info->new LimitedBody(responseLimit));
            if(response.statusCode()==401 && retry401) return callRetry(method,url,body,responseLimit,refreshAfterUnauthorized(usedToken));
            return response;
        } catch(Exception ex) { if(ex instanceof ServiceUnavailableException s) throw s; throw unavailable(); }
    }
    private HttpResponse<byte[]> callRetry(String method,String url,byte[] body,int responseLimit,String renewedToken) {
        try {
            var builder=HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(12))
                .header("Authorization","Zoho-oauthtoken "+renewedToken);
            if("GET".equals(method)) builder.header("Cache-Control","no-cache, no-store").header("Pragma","no-cache");
            if(body==null) builder.method(method,HttpRequest.BodyPublishers.noBody());
            else builder.method(method,HttpRequest.BodyPublishers.ofByteArray(body))
    .header("Content-Type","application/octet-stream")
    .header("compress","false")
    .header("Cache-Control","no-store");
            return http.send(builder.build(),info->new LimitedBody(responseLimit));
        } catch(Exception ex) { throw unavailable(); }
    }
    private String objectUrl(String id) { return bucketUrl.replaceAll("/+$","")+"/"+enc(key(id)); }
    public long put(String id,byte[] ciphertext) {
        if(!configured() || ciphertext.length<29 || ciphertext.length>5000028) throw unavailable();
        var r=call("PUT",objectUrl(id),ciphertext,true,65536);
        if(r.statusCode()!=200 && r.statusCode()!=201) throw unavailable();
        return 1L;
    }
    public byte[] read(String id,long version) {
        if(!configured() || version!=1) throw unavailable();
        var r=call("GET",objectUrl(id),null,true,5000028);
        if(r.statusCode()!=200 || r.body().length<29 || r.body().length>5000028) throw unavailable();
        return r.body();
    }
    public boolean exists(String id,long version) {
        if(!configured() || version!=1) throw unavailable();
        var r=call("GET",objectUrl(id),null,true,5000028);
        if(r.statusCode()==404) return false;
        if(r.statusCode()!=200 || r.body().length>5000028) throw unavailable();
        return true;
    }
    public void delete(String id) {
        if(!configured()) throw unavailable();
        try {
            String endpoint=api.replaceAll("/+$","")+"/baas/v1/project/"+enc(project)+"/bucket/object?bucket_name="+enc(bucket);
            byte[] payload=json.writeValueAsBytes(Map.of("objects",List.of(Map.of("key",key(id)))));
            String usedToken=token(false);
            HttpRequest req=HttpRequest.newBuilder(URI.create(endpoint)).timeout(Duration.ofSeconds(8))
                .header("Authorization","Zoho-oauthtoken "+usedToken).header("CATALYST-ORG",organization)
                .header("environment",environment).header("Content-Type","application/json")
                .PUT(HttpRequest.BodyPublishers.ofByteArray(payload)).build();
            var response=http.send(req,info->new LimitedBody(65536));
            if(response.statusCode()==401) { String refreshed=refreshAfterUnauthorized(usedToken); req=HttpRequest.newBuilder(URI.create(endpoint)).timeout(Duration.ofSeconds(8))
                .header("Authorization","Zoho-oauthtoken "+refreshed).header("CATALYST-ORG",organization).header("environment",environment)
                .header("Content-Type","application/json").PUT(HttpRequest.BodyPublishers.ofByteArray(payload)).build();
                response=http.send(req,info->new LimitedBody(65536)); }
            if(response.statusCode()!=200) throw unavailable();
            JsonNode root=json.readTree(response.body());
            if(!"success".equals(root.path("status").asString())) throw unavailable();
        } catch(Exception ex) { if(ex instanceof ServiceUnavailableException s) throw s; throw unavailable(); }
    }

    private static final class LimitedBody implements HttpResponse.BodySubscriber<byte[]> {
        private final HttpResponse.BodySubscriber<byte[]> sink=HttpResponse.BodySubscribers.ofByteArray();
        private java.util.concurrent.Flow.Subscription subscription;
        private int remaining;
        LimitedBody(int limit) { remaining=limit; }
        public java.util.concurrent.CompletionStage<byte[]> getBody() { return sink.getBody(); }
        public void onSubscribe(java.util.concurrent.Flow.Subscription s) { subscription=s; sink.onSubscribe(s); }
        public void onNext(List<java.nio.ByteBuffer> chunks) {
            for(var chunk:chunks) if(chunk.remaining()>remaining) {
                subscription.cancel(); sink.onError(unavailable()); return;
            } else remaining-=chunk.remaining();
            sink.onNext(chunks);
        }
        public void onComplete() { sink.onComplete(); }
        public void onError(Throwable error) { sink.onError(error); }
    }
}
