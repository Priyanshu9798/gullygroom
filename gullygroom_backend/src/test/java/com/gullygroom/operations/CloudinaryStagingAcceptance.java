package com.gullygroom.operations;

import java.io.*;
import java.net.URI;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

// Deliberately outside Surefire's default class patterns. No Spring context or hosted DB.
class CloudinaryStagingAcceptance {
    private final HttpClient http=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4))
        .followRedirects(HttpClient.Redirect.NEVER).build();
    private final ObjectMapper json=new ObjectMapper();
    private final Clock clock=Clock.systemUTC();
    private final CloudinaryMedia media=new CloudinaryMedia(json,clock);

    private static void check(boolean ok) {
        if(!ok) throw new IllegalStateException();
    }

    private HttpResponse<byte[]> fetch(String url) throws Exception {
        return fetch(url,"image/jpeg");
    }
    private HttpResponse<byte[]> fetch(String url,String accept) throws Exception {
        return http.send(HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(10))
            .header("Accept",accept).build(),HttpResponse.BodyHandlers.ofByteArray());
    }
    private void denied(String url) throws Exception {
        check(Set.of(401,403,404).contains(fetch(url).statusCode()));
    }
    private static void clean(byte[] bytes) throws Exception {
        check(bytes.length>0 && bytes.length<500000 && ImageIO.read(new ByteArrayInputStream(bytes))!=null);
        String payload=new String(bytes,StandardCharsets.ISO_8859_1);
        check(!payload.contains("Exif") && !payload.contains("Synthetic only") && !payload.contains("GPSLatitude"));
    }

    // Only synthetic inline bytes, the literal signed preset and the fixed image endpoint.
    private HttpResponse<byte[]> submit(MediaProvider.Grant grant,byte[] jpeg) throws Exception {
        var fields=new TreeMap<>(grant.fields());
        fields.put("file","data:image/jpeg;base64,"+Base64.getEncoder().encodeToString(jpeg));
        String boundary="gg"+UUID.randomUUID();
        var body=new StringBuilder();
        fields.forEach((name,value)->body.append("--").append(boundary)
            .append("\r\nContent-Disposition: form-data; name=\"").append(name).append("\"\r\n\r\n")
            .append(value).append("\r\n"));
        body.append("--").append(boundary).append("--\r\n");
        return http.send(HttpRequest.newBuilder(URI.create(grant.endpoint())).timeout(Duration.ofSeconds(10))
            .header("Content-Type","multipart/form-data; boundary="+boundary)
            .POST(HttpRequest.BodyPublishers.ofString(body.toString())).build(),HttpResponse.BodyHandlers.ofByteArray());
    }

    @Test void stagingOnly() {
        String stage="approval and configuration";
        var ids=new ArrayList<String>();
        boolean passed=false;
        try {
            check("true".equals(System.getProperty("gg.accept.cloudinary")));
            media.cloud=System.getenv("MEDIA_CLOUD");
            media.key=System.getenv("MEDIA_API_KEY");
            media.secret=System.getenv("MEDIA_API_SECRET");
            media.preset=System.getenv("MEDIA_SIGNED_PRESET");
            media.ingestion=true;
            check(media.enabled() && media.preset.equals("gullygroom_staging_signed")
                && ("approved:"+media.cloud).equals(System.getenv("GG_APPROVED_STAGING_CLOUD")));
            stage="synthetic fixture";
            byte[] tagged=PhotoIngestionTest.fixture("gps.jpg");
            var out=new ByteArrayOutputStream();
            PhotoDecoder.convert(tagged,6000,20000000,out);
            byte[] normalized=out.toByteArray();
            clean(normalized);
            String id="gg_accept_"+UUID.randomUUID();
            ids.add(id);
            stage="expired signature";
            var expired=submit(media.grant(id,clock.instant().minusSeconds(600)),normalized);
            check(Set.of(400,401,403).contains(expired.statusCode()));
            String reason=json.readTree(expired.body()).path("error").path("message").asString().toLowerCase(Locale.ROOT);
            check(reason.contains("timestamp") || reason.contains("stale") || reason.contains("expired"));

            stage="single-use object and replay";
            var signed=media.grant(id,clock.instant().plusSeconds(300));
            var created=submit(signed,tagged);
            check(created.statusCode()==200);
            var first=json.readTree(created.body());
            check("authenticated".equals(first.path("type").asString()) && id.equals(first.path("public_id").asString()));
            long version=first.path("version").asLong();
            check(version>0);
            var replay=submit(signed,normalized);
            check(replay.statusCode()==200);
            var result=json.readTree(replay.body());
            check(result.path("existing").asBoolean(false) && result.path("version").asLong()==version
                && result.path("bytes").asLong()==tagged.length);
            stage="original and unsigned transformation";
            String cdn="https://res.cloudinary.com/"+media.cloud+"/image/";
            denied(cdn+"authenticated/v"+version+"/"+id+".jpg");
            denied(cdn+"upload/v"+version+"/"+id+".jpg");
            denied(cdn+"authenticated/c_limit,w_311/v"+version+"/"+id+".jpg");
            stage="signed transform and metadata";
            var response=fetch(media.variants(id,version,"COVER").get(320));
            check(response.statusCode()==200 && response.headers().firstValue("Content-Type").orElse("").startsWith("image/jpeg"));
            clean(response.body());
            stage="browser Accept header";
            String accept="image/avif,image/webp,image/apng,image/*,*/*;q=0.8";
            var variants=media.variants(id,version,"COVER");
            var jpeg=fetch(variants.get(320),accept);
            check(jpeg.statusCode()==200 && jpeg.headers().firstValue("Content-Type").orElse("").startsWith("image/jpeg"));
            clean(jpeg.body());
            var webp=fetch(variants.get(640),accept);
            check(webp.statusCode()==200 && webp.headers().firstValue("Content-Type").orElse("").startsWith("image/webp"));
            check(webp.body().length>12 && webp.body().length<500000);
            var payload=new String(webp.body(),java.nio.charset.StandardCharsets.ISO_8859_1);
            check(payload.startsWith("RIFF") && payload.startsWith("WEBP",8) &&
                !payload.contains("EXIF") && !payload.contains("Synthetic only") && !payload.contains("GPSLatitude"));

            stage="private avatar";
            String avatar="gg_accept_"+UUID.randomUUID();
            ids.add(avatar);
            var saved=media.upload(avatar,normalized);
            check(media.variants(avatar,saved.version(),"AVATAR").isEmpty());
            denied(cdn+"authenticated/v"+saved.version()+"/"+avatar+".jpg");
            clean(media.avatar(avatar,saved.version()));
            passed=true;
        } catch(Exception failure) {
            // Provider errors may contain signed request values. Report only a fixed stage.
        } finally {
            boolean removed=true;
            for(String id:ids) {
                try { media.delete(id); }
                catch(Exception e) {
                    removed=false;
                    System.err.println("Check cleanup of synthetic object "+id);
                }
            }
            if(!removed) throw new AssertionError((passed ? "Checks passed" : "Stopped at "+stage)
                + ". Synthetic cleanup incomplete");
        }
        if(!passed) throw new AssertionError("Acceptance stopped at "+stage);
    }
}
