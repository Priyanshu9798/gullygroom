package com.gullygroom.operations;

import com.gullygroom.common.exception.ServiceUnavailableException;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.*;
import java.util.*;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
class CloudinaryMedia implements MediaProvider {
    @Value("${MEDIA_INGESTION_ENABLED:false}") boolean ingestion;
    @Value("${MEDIA_CLOUD:}") String cloud;
    @Value("${MEDIA_API_KEY:}") String key;
    @Value("${MEDIA_API_SECRET:}") String secret;
    @Value("${MEDIA_SIGNED_PRESET:}") String preset;
    @Value("${MEDIA_DELIVERY_ENABLED:true}") boolean delivery=true;
    @Value("${MEDIA_CLEANUP_ENABLED:${MEDIA_INGESTION_ENABLED:false}}") Boolean cleanup;
    private final ObjectMapper json;
    private final Clock clock;
    // No discovery, network calls or transformations on startup.
    private static class Client {
        static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3))
            .followRedirects(HttpClient.Redirect.NEVER).build();
    }
    CloudinaryMedia(ObjectMapper json, Clock clock) {
        this.json = json;
        this.clock = clock;
    }

    public String name() { return "cloudinary:" + cloud; }
    public boolean enabled() { return configured() && ingestion && preset.matches("[a-zA-Z0-9_-]{1,100}"); }
    public boolean deliveryEnabled() { return configured() && delivery; }
    public boolean cleanupEnabled() { return configured() && (cleanup == null ? ingestion : cleanup); }
    boolean configured() {
        return cloud.matches("[a-zA-Z0-9_-]{1,64}") && key.matches("[0-9]+") &&
            !secret.isBlank();
    }

    private String api() { return "https://api.cloudinary.com/v1_1/" + cloud + "/"; }
    private static ServiceUnavailableException unavailable() {
        return new ServiceUnavailableException(com.gullygroom.common.exception.ErrorCode.PHOTO_PROVIDER_UNAVAILABLE,
            "Photo storage unavailable. Retry later.");
    }
    private byte[] digest(String input) {
        try {
            return MessageDigest.getInstance("SHA-256").digest((input+secret).getBytes(StandardCharsets.UTF_8));
        } catch (java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    private Map<String,String> signed(Map<String,String> params) {
        if (!configured()) throw unavailable();
        var result = new TreeMap<>(params);
        String canonical = result.entrySet().stream().map(e -> e.getKey()+"="+e.getValue())
            .collect(Collectors.joining("&"));
        result.put("signature", HexFormat.of().formatHex(digest(canonical)));
        result.put("api_key", key);
        return result;
    }

    Grant grant(String object, Instant expires) {
        if (!enabled()) throw unavailable();
        // Cloudinary checks a one-hour signature window. Align its end with our short grant.
        return new Grant(api()+"image/upload", signed(Map.of(
            "timestamp", Long.toString(expires.minusSeconds(3600).getEpochSecond()),
            "public_id", object, "type", "authenticated", "overwrite", "false",
            "allowed_formats", "jpg", "upload_preset", preset, "access_control", "[]")));
    }

    private HttpRequest.Builder request(String url) {
        if (!configured()) throw unavailable();
        return HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(8));
    }

    static byte[] fetch(HttpRequest.Builder req,String type,int limit) {
        var request=req.build();
        var pending=Client.HTTP.sendAsync(request,info->{
            String mime=info.headers().firstValue("Content-Type").orElse("").split(";",2)[0].trim();
            if(info.statusCode()/100!=2 || !type.equalsIgnoreCase(mime) ||
                info.headers().firstValueAsLong("Content-Length").orElse(0)>limit) throw unavailable();
            return new LimitedBody(limit);
        });
        try {
            return pending.get(request.timeout().orElse(Duration.ofSeconds(8)).toMillis(),
                java.util.concurrent.TimeUnit.MILLISECONDS).body();
        } catch(InterruptedException e) {
            Thread.currentThread().interrupt();
            throw unavailable();
        } catch(java.util.concurrent.ExecutionException | java.util.concurrent.TimeoutException e) {
            throw unavailable();
        } finally { pending.cancel(true); }
    }

    private static final class LimitedBody implements HttpResponse.BodySubscriber<byte[]> {
        private final HttpResponse.BodySubscriber<byte[]> sink=HttpResponse.BodySubscribers.ofByteArray();
        private java.util.concurrent.Flow.Subscription subscription;
        private int remaining;
        LimitedBody(int limit) { remaining=limit; }
        public java.util.concurrent.CompletionStage<byte[]> getBody() { return sink.getBody(); }
        public void onSubscribe(java.util.concurrent.Flow.Subscription s) { subscription=s; sink.onSubscribe(s); }
        public void onNext(List<java.nio.ByteBuffer> chunks) {
            for(var chunk:chunks) {
                if(chunk.remaining()>remaining) {
                    subscription.cancel();
                    sink.onError(unavailable());
                    return;
                }
                remaining-=chunk.remaining();
            }
            sink.onNext(chunks);
        }
        public void onComplete() { sink.onComplete(); }
        public void onError(Throwable e) { sink.onError(e); }
    }

    // Provider error payloads can include echoed signatures. Never propagate parser details.
    tools.jackson.databind.JsonNode providerObject(byte[] response) {
        try {
            var n=json.readTree(response);
            if(n!=null && n.isObject()) {
                var controls=n.path("access_control");
                if(controls.isMissingNode() || controls.isArray() && controls.size()==0) return n;
            }
        } catch(tools.jackson.core.JacksonException ignored) {
            throw unavailable();
        }
        throw unavailable();
    }

    private byte[] send(HttpRequest.Builder req) { return fetch(req,"application/json",65536); }

    private final java.util.concurrent.Semaphore uploads=new java.util.concurrent.Semaphore(2);

    public Verified upload(String object, byte[] jpeg) {
        if(!uploads.tryAcquire()) throw unavailable();
        try { return uploadOnce(object,jpeg); }
        finally { uploads.release(); }
    }

    private Verified uploadOnce(String object, byte[] jpeg) {
        // The file and resource endpoint are not covered by a Cloudinary signature.
        // They must both be selected here, never by a holder of a browser grant.
        var ticket=grant(object,clock.instant().plusSeconds(300));
        var response=multipart(ticket,jpeg,"photo.jpg","image/jpeg");
        var n=providerObject(response);
        if(n.path("existing").asBoolean(false) || n.path("overwritten").asBoolean(false) ||
            !object.equals(n.path("public_id").asString()) || !"jpg".equals(n.path("format").asString()) ||
            n.path("bytes").asLong()!=jpeg.length || !"authenticated".equals(n.path("type").asString()) ||
            !"image".equals(n.path("resource_type").asString())) throw unavailable();
        return new Verified(object,"jpg",n.path("width").asInt(),n.path("height").asInt(),
            jpeg.length,n.path("version").asLong());
    }

    private byte[] multipart(Grant ticket,byte[] jpeg,String filename,String mime) {
        String boundary="gg"+UUID.randomUUID();
        StringBuilder prefix=new StringBuilder();
        ticket.fields().forEach((k,v)->prefix.append("--").append(boundary)
            .append("\r\nContent-Disposition: form-data; name=\"").append(k).append("\"\r\n\r\n")
            .append(v).append("\r\n"));
        prefix.append("--").append(boundary)
            .append("\r\nContent-Disposition: form-data; name=\"file\"; filename=\""+filename+"\"\r\nContent-Type: "+mime+"\r\n\r\n");
        var body=HttpRequest.BodyPublishers.concat(HttpRequest.BodyPublishers.ofString(prefix.toString()),
            HttpRequest.BodyPublishers.ofByteArray(jpeg),HttpRequest.BodyPublishers.ofString("\r\n--"+boundary+"--\r\n"));
        return send(request(ticket.endpoint()).header("Content-Type","multipart/form-data; boundary="+boundary).POST(body));
    }

    long putDocument(String object,byte[] ciphertext) {
        var ticket=new Grant(api()+"raw/upload", signed(Map.of(
            "timestamp",Long.toString(clock.instant().getEpochSecond()),"public_id",object,
            "type","authenticated","overwrite","false")));
        var n=providerObject(multipart(ticket,ciphertext,"sealed.bin","application/octet-stream"));
        if(n.path("existing").asBoolean(false) || n.path("overwritten").asBoolean(false) ||
            !object.equals(n.path("public_id").asString()) || n.path("bytes").asLong()!=ciphertext.length ||
            !"authenticated".equals(n.path("type").asString()) || !"raw".equals(n.path("resource_type").asString()) ||
            n.path("version").asLong()<1) throw unavailable();
        return n.path("version").asLong();
    }

    byte[] getDocument(String object,long version) {
        return fetch(request(signedDelivery("raw","",object,version)),"application/octet-stream",5000028);
    }

    boolean documentExists(String object,long version) {
        if(version<1) throw unavailable();
        try {
            var response=Client.HTTP.send(request(signedDelivery("raw","",object,version)).GET().build(),
                HttpResponse.BodyHandlers.discarding());
            if(response.statusCode()==404) return false;
            if(response.statusCode()==200) return true;
            throw unavailable();
        } catch(InterruptedException ex) { Thread.currentThread().interrupt(); throw unavailable(); }
          catch(java.io.IOException ex) { throw unavailable(); }
    }

    void deleteDocument(String object) {
        if(!cleanupEnabled()) throw unavailable();
        var params=signed(Map.of("timestamp",Long.toString(clock.instant().getEpochSecond()),
            "type","authenticated","invalidate","true","public_id",object));
        String form=params.entrySet().stream().map(e->e.getKey()+"="+URLEncoder.encode(e.getValue(),StandardCharsets.UTF_8))
            .collect(Collectors.joining("&"));
        String result=providerObject(send(request(api()+"raw/destroy").header("Content-Type","application/x-www-form-urlencoded")
            .POST(HttpRequest.BodyPublishers.ofString(form)))).path("result").asString();
        if(!Set.of("ok","not found").contains(result)) throw unavailable();
    }

    // Cloudinary Node SDK 2.9: the version is a delivery path segment only.
    // Our server-generated keys contain no path separators or URL-escaped characters.
    String signedDelivery(String resource,String transform,String object,long version) {
        if(!configured() || version<1 || !object.matches("[A-Za-z0-9_.-]+")) throw unavailable();
        String prefix=transform.isEmpty() ? "" : transform+"/";
        String signature=Base64.getUrlEncoder().withoutPadding()
            .encodeToString(digest(prefix+object)).substring(0,8);
        return "https://res.cloudinary.com/"+cloud+"/"+resource+"/authenticated/s--"+signature+
            "--/"+prefix+"v"+version+"/"+object;
    }

    private String url(String object,long version,int width,boolean square,boolean jpeg) {
        String format=jpeg ? "f_jpg" : "f_webp";
        String transform=(square ? "c_fill,"+format+",g_auto,h_"+width : "c_limit,"+format)
            +",q_auto:good,w_"+width;
        return signedDelivery("image",transform,object,version);
    }

    public Map<Integer,String> variants(String object,long version,String kind) {
        if (!deliveryEnabled() || !Set.of("COVER","GALLERY","SERVICE","BARBER","PORTFOLIO").contains(kind)) return Map.of();
        int[] sizes = switch(kind) {
            case "BARBER" -> new int[]{128,256};
            case "SERVICE" -> new int[]{320,640};
            case "COVER" -> new int[]{320,640,1280,1920};
            default -> new int[]{320,640,1280};
        };
        var result = new TreeMap<Integer,String>();
        // Keep one independently signed JPEG as the compact compatibility fallback.
        for (int w : sizes) result.put(w,url(object,version,w,kind.equals("BARBER"),w==sizes[0]));
        return result;
    }

    public MediaLibrary.Delivery delivery(String object,long version,String kind,int width,int height) {
        var legacy=variants(object,version,kind);
        if(legacy.isEmpty() || width<1 || height<1) return null;
        boolean square=kind.equals("BARBER");
        int limit=square ? Math.min(width,height) : width;
        var webp=new TreeMap<Integer,String>();
        for(int profile:legacy.keySet()) {
            int actual=Math.min(profile,limit);
            webp.put(actual,url(object,version,square ? actual : profile,square,false));
            if(actual==limit) break;
        }
        int first=webp.firstKey();
        String jpeg=url(object,version,square ? first : Collections.min(legacy.keySet()),square,true);
        return new MediaLibrary.Delivery(version,width,height,webp,jpeg);
    }

    public byte[] avatar(String object,long version) {
        if (!deliveryEnabled()) throw unavailable();
        return fetch(request(url(object,version,256,true,true)),"image/jpeg",512000);
    }

    public void delete(String object) {
        if (!cleanupEnabled()) throw unavailable();
        var params = signed(Map.of("timestamp",Long.toString(clock.instant().getEpochSecond()),
            "type","authenticated","invalidate","true","public_id",object));
        String form = params.entrySet().stream().map(e -> e.getKey()+"="+URLEncoder.encode(e.getValue(),StandardCharsets.UTF_8))
            .collect(Collectors.joining("&"));
        var response = send(request(api()+"image/destroy").header("Content-Type","application/x-www-form-urlencoded")
            .POST(HttpRequest.BodyPublishers.ofString(form)));
        String result = providerObject(response).path("result").asString();
        if (!Set.of("ok","not found").contains(result)) throw unavailable();
    }
}
