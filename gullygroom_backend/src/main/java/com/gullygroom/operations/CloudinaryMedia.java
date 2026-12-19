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
    @Value("${MEDIA_CLOUD:}") String cloud;
    @Value("${MEDIA_API_KEY:}") String key;
    @Value("${MEDIA_API_SECRET:}") String secret;
    @Value("${MEDIA_SIGNED_PRESET:}") String preset;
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
    public boolean enabled() {
        return cloud.matches("[a-zA-Z0-9_-]{1,64}") && key.matches("[0-9]+") &&
            !secret.isBlank() && preset.matches("[a-zA-Z0-9_-]{1,100}");
    }

    private String api() { return "https://api.cloudinary.com/v1_1/" + cloud + "/"; }
    private static ServiceUnavailableException unavailable() {
        return new ServiceUnavailableException("Photo storage unavailable. Retry later.");
    }
    private byte[] digest(String input) {
        try {
            return MessageDigest.getInstance("SHA-256").digest((input+secret).getBytes(StandardCharsets.UTF_8));
        } catch (java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    private Map<String,String> signed(Map<String,String> params) {
        if (!enabled()) throw unavailable();
        var result = new TreeMap<>(params);
        String canonical = result.entrySet().stream().map(e -> e.getKey()+"="+e.getValue())
            .collect(Collectors.joining("&"));
        result.put("signature", HexFormat.of().formatHex(digest(canonical)));
        result.put("api_key", key);
        return result;
    }

    public Grant grant(String object, Instant expires) {
        // Cloudinary checks a one-hour signature window. Align its end with our short grant.
        return new Grant(api()+"image/upload", signed(Map.of(
            "timestamp", Long.toString(expires.minusSeconds(3600).getEpochSecond()),
            "public_id", object, "type", "authenticated", "overwrite", "false",
            "allowed_formats", "jpg,jpeg,png,webp", "upload_preset", preset)));
    }

    private HttpRequest.Builder request(String url) {
        if (!enabled()) throw unavailable();
        return HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(8));
    }

    private HttpResponse<byte[]> send(HttpRequest.Builder req) {
        try {
            var response = Client.HTTP.send(req.build(), HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode()/100 != 2) throw unavailable();
            return response;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw unavailable();
        } catch (java.io.IOException e) { throw unavailable(); }
    }

    public Verified inspect(String object) {
        String auth = Base64.getEncoder().encodeToString((key+":"+secret).getBytes(StandardCharsets.UTF_8));
        var response = send(request(api()+"resources/image/authenticated/"+object)
            .header("Authorization","Basic "+auth));
        var n = json.readTree(response.body());
        if (!"authenticated".equals(n.path("type").asString()) ||
            !"image".equals(n.path("resource_type").asString())) throw unavailable();
        return new Verified(n.path("public_id").asString(), n.path("format").asString(),
            n.path("width").asInt(), n.path("height").asInt(), n.path("bytes").asLong(),
            n.path("version").asLong());
    }

    private String url(String object, long version, int width, boolean square, boolean privateAvatar) {
        String transform = (square ? "c_fill,g_auto,h_"+width : "c_limit") +
            (privateAvatar ? ",f_jpg" : ",f_auto") + ",q_auto:good,w_" + width;
        String path = transform + "/v" + version + "/" + object;
        String signature = Base64.getUrlEncoder().withoutPadding().encodeToString(digest(path)).substring(0,8);
        return "https://res.cloudinary.com/"+cloud+"/image/authenticated/s--"+signature+"--/"+path;
    }

    public Map<Integer,String> variants(String object,long version,String kind) {
        if (!enabled() || kind.equals("AVATAR")) return Map.of();
        int[] sizes = switch(kind) {
            case "BARBER" -> new int[]{128,256};
            case "SERVICE" -> new int[]{320,640};
            case "COVER" -> new int[]{320,640,1280,1920};
            default -> new int[]{320,640,1280};
        };
        var result = new TreeMap<Integer,String>();
        for (int w : sizes) result.put(w,url(object,version,w,kind.equals("BARBER"),false));
        return result;
    }

    public byte[] avatar(String object,long version) {
        var response = send(request(url(object,version,256,true,true)));
        if (!response.headers().firstValue("Content-Type").orElse("").startsWith("image/jpeg") ||
            response.body().length>512000) throw unavailable();
        return response.body();
    }

    public void delete(String object) {
        var params = signed(Map.of("timestamp",Long.toString(clock.instant().getEpochSecond()),
            "type","authenticated","invalidate","true","public_id",object));
        String form = params.entrySet().stream().map(e -> e.getKey()+"="+URLEncoder.encode(e.getValue(),StandardCharsets.UTF_8))
            .collect(Collectors.joining("&"));
        var response = send(request(api()+"image/destroy").header("Content-Type","application/x-www-form-urlencoded")
            .POST(HttpRequest.BodyPublishers.ofString(form)));
        String result = json.readTree(response.body()).path("result").asString();
        if (!Set.of("ok","not found").contains(result)) throw unavailable();
    }
}
