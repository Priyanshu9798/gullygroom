package com.gullygroom.operations;

import java.io.*;
import java.net.URI;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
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

    // A new manifest for each attempt. Never take deletion IDs from a file or prefix.
    final String run = "gg_accept_"+UUID.randomUUID();
    private final Map<String,Long> createdVersions = new LinkedHashMap<>();
    private Path ledger;

    void record(String id,String action,long version) throws IOException {
        Files.writeString(ledger,clock.instant()+" "+id+" "+action+" "+version+"\n",
            StandardOpenOption.APPEND);
    }

    private String reserve(String purpose) throws IOException {
        String id=run+"_"+purpose;
        record(id,"planned",0);
        createdVersions.put(id,0L);
        return id;
    }

    private void created(String id,long version) throws IOException {
        check(version>0 && createdVersions.containsKey(id));
        createdVersions.put(id,version);
        record(id,"created",version);
    }

    long remoteVersion(String id) throws Exception {
        check(createdVersions.containsKey(id));
        var basic=Base64.getEncoder().encodeToString((media.key+":"+media.secret).getBytes(StandardCharsets.UTF_8));
        var request=HttpRequest.newBuilder(URI.create("https://api.cloudinary.com/v1_1/"+media.cloud+
            "/resources/image/authenticated/"+id)).timeout(Duration.ofSeconds(8))
            .header("Authorization","Basic "+basic).build();
        var result=http.send(request,HttpResponse.BodyHandlers.ofByteArray());
        if(result.statusCode()==404) return 0;
        check(result.statusCode()==200);
        var asset=json.readTree(result.body());
        check(id.equals(asset.path("public_id").asString()) && asset.path("version").asLong()>0);
        return asset.path("version").asLong();
    }

    static boolean mayRemove(String run,String id,long expected,long actual) {
        return expected>0 && expected==actual &&
            (id.equals(run+"_cover") || id.equals(run+"_avatar"));
    }

    void destroy(String id) { media.delete(id); }

    void cleanAsset(String id,long expected) throws Exception {
        for(int attempt=0;attempt<2;attempt++) {
            long actual=remoteVersion(id);
            if(actual==0) {
                check(attempt>0 || expected==0);
                record(id,"absent",expected);
                return;
            }
            if(expected==0 && createdVersions.containsKey(id)) {
                expected=actual;
                record(id,"recovered-created-version",actual);
            }
            check(mayRemove(run,id,expected,actual));
            record(id,"delete-attempt",expected);
            try { destroy(id); } catch(Exception ambiguous) {
                // Recheck the exact version before another attempt.
            }
            if(remoteVersion(id)==0) {
                record(id,"absence-confirmed",expected);
                return;
            }
        }
        throw new IllegalStateException();
    }

    static boolean isolated(String cloud,String production,String approval) {
        return production!=null && production.matches("[a-zA-Z0-9_-]{1,64}") &&
            cloud!=null && !production.equalsIgnoreCase(cloud) && ("approved:"+cloud).equals(approval);
    }

    static boolean developmentOnly(String cloud,String approval,String attestation) {
        return cloud!=null && cloud.matches("[a-zA-Z0-9_-]{1,64}") &&
            ("approved:"+cloud).equals(approval) && "true".equals(attestation);
    }

    @Test
    @EnabledIfSystemProperty(named="gg.accept.cloudinary.concurrent",matches="true")
    void twoConcurrentPrivateUploads() throws Exception {
        check("true".equals(System.getProperty("gg.accept.cloudinary")));
        media.cloud=System.getenv("MEDIA_CLOUD"); media.key=System.getenv("MEDIA_API_KEY");
        media.secret=System.getenv("MEDIA_API_SECRET"); media.preset=System.getenv("MEDIA_SIGNED_PRESET");
        media.ingestion=true;
        check(media.enabled() && "gullygroom_staging_signed".equals(media.preset) &&
            developmentOnly(media.cloud,System.getenv("GG_APPROVED_STAGING_CLOUD"),System.getenv("GG_NO_PRODUCTION_CLOUD_ATTESTED")));
        var directory=Path.of(System.getenv("GG_SYNTHETIC_LEDGER_DIR")).toRealPath();
        check(!directory.startsWith(Path.of("..").toRealPath()));
        ledger=Files.createFile(directory.resolve(run+".log"));
        byte[] tagged=PhotoIngestionTest.fixture("gps.jpg");
        var out=new ByteArrayOutputStream(); PhotoDecoder.convert(tagged,6000,20000000,out);
        byte[] normalized=out.toByteArray(); clean(normalized);
        String cover=reserve("cover"), avatar=reserve("avatar");
        ExecutorService pool=Executors.newFixedThreadPool(2);
        try {
            var first=pool.submit(() -> media.upload(cover,normalized));
            var second=pool.submit(() -> media.upload(avatar,normalized));
            for(var item:List.of(Map.entry(cover,first),Map.entry(avatar,second))) {
                try { created(item.getKey(),item.getValue().get(12,TimeUnit.SECONDS).version()); }
                catch(ExecutionException ex) { throw new IllegalStateException("Concurrent provider upload rejected"); }
            }
            for(var item:createdVersions.entrySet()) {
                check(item.getValue()>0);
                denied("https://res.cloudinary.com/"+media.cloud+"/image/authenticated/v"+item.getValue()+"/"+item.getKey()+".jpg");
                clean(media.avatar(item.getKey(),item.getValue()));
            }
        } finally {
            pool.shutdownNow();
            boolean removed=true;
            for(String id:createdVersions.keySet()) {
                try { cleanAsset(id,createdVersions.get(id)); }
                catch(Exception e) { removed=false; System.err.println("Check cleanup of synthetic object "+id); }
            }
            if(!removed) throw new AssertionError("Concurrent synthetic cleanup incomplete");
        }
    }

    @Test void stagingOnly() {
        String stage="approval and configuration";

        boolean passed=false;
        try {
            check("true".equals(System.getProperty("gg.accept.cloudinary")));
            media.cloud=System.getenv("MEDIA_CLOUD");
            media.key=System.getenv("MEDIA_API_KEY");
            media.secret=System.getenv("MEDIA_API_SECRET");
            media.preset=System.getenv("MEDIA_SIGNED_PRESET");
            media.ingestion=true;
            boolean productionProvisioned=System.getenv("GG_PRODUCTION_CLOUD")!=null;
            check(media.enabled() && media.preset.equals("gullygroom_staging_signed") &&
                (productionProvisioned ?
                    isolated(media.cloud,System.getenv("GG_PRODUCTION_CLOUD"),System.getenv("GG_APPROVED_STAGING_CLOUD")) :
                    developmentOnly(media.cloud,System.getenv("GG_APPROVED_STAGING_CLOUD"),System.getenv("GG_NO_PRODUCTION_CLOUD_ATTESTED"))));
            stage="synthetic ledger";
            var directory=Path.of(System.getenv("GG_SYNTHETIC_LEDGER_DIR")).toRealPath();
            check(!directory.startsWith(Path.of("..").toRealPath()));
            ledger=Files.createFile(directory.resolve(run+".log"));
            stage="synthetic fixture";
            byte[] tagged=PhotoIngestionTest.fixture("gps.jpg");
            var out=new ByteArrayOutputStream();
            PhotoDecoder.convert(tagged,6000,20000000,out);
            byte[] normalized=out.toByteArray();
            clean(normalized);
            String id=reserve("cover");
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
            var controls=first.path("access_control");
            if(controls.isArray()) {
                var types=new java.util.TreeSet<String>();
                for(var control:controls) types.add(control.path("access_type").asString("missing"));
                System.err.println("Synthetic provider access types="+types);
            }
            check("authenticated".equals(first.path("type").asString()) && id.equals(first.path("public_id").asString()));
            long version=first.path("version").asLong();
            check(!first.path("existing").asBoolean(false) && !first.path("overwritten").asBoolean(false));
            created(id,version);
            check(version>0);
            var replay=submit(signed,normalized);
            check(replay.statusCode()==200);
            var result=json.readTree(replay.body());
            check(result.path("existing").asBoolean(false) && result.path("version").asLong()==version
                && result.path("bytes").asLong()==tagged.length);
            stage="original and unsigned transformation";
            stage="uploaded dimensions";
            check(first.path("width").asInt()==16 && first.path("height").asInt()==12);
            // Provider metadata may include default access rules. Test actual anonymous URLs below.
            String cdn="https://res.cloudinary.com/"+media.cloud+"/image/";
            stage="authenticated unsigned original denial";
            denied(cdn+"authenticated/v"+version+"/"+id+".jpg");
            stage="public upload path denial";
            denied(cdn+"upload/v"+version+"/"+id+".jpg");
            stage="unsigned transformation denial";
            denied(cdn+"authenticated/c_limit,w_311/v"+version+"/"+id+".jpg");
            stage="signed transform and metadata";
            var response=fetch(media.variants(id,version,"COVER").get(320));
            check(response.statusCode()==200 && response.headers().firstValue("Content-Type").orElse("").startsWith("image/jpeg"));
            clean(response.body());
            stage="browser Accept header";
            String accept="image/avif,image/webp,image/apng,image/*,*/*;q=0.8";
            var variants=media.variants(id,version,"COVER");
            denied(variants.get(320).replaceFirst("s--[^/]+--/", "s--invalid0--/"));
            var jpeg=fetch(variants.get(320),accept);
            check(jpeg.statusCode()==200 && jpeg.headers().firstValue("Content-Type").orElse("").startsWith("image/jpeg"));
            clean(jpeg.body());
            var webp=fetch(variants.get(640),accept);
            check(webp.statusCode()==200 && webp.headers().firstValue("Content-Type").orElse("").startsWith("image/webp"));
            check(webp.body().length>12 && webp.body().length<500000);
            clean(webp.body());
            var payload=new String(webp.body(),java.nio.charset.StandardCharsets.ISO_8859_1);
            check(payload.startsWith("RIFF") && payload.startsWith("WEBP",8) &&
                !payload.contains("EXIF") && !payload.contains("Synthetic only") && !payload.contains("GPSLatitude"));

            stage="application dimensions and explicit fallback";
            var display=media.delivery(id,version,"COVER",16,12);
            check(display.webp().keySet().equals(Set.of(16)) && display.jpeg().equals(variants.get(320)));
            var actual=fetch(display.webp().get(16),accept);
            check(actual.statusCode()==200 && actual.headers().firstValue("Content-Type").orElse("").startsWith("image/webp"));
            for(byte[] rendered:List.of(actual.body(),jpeg.body())) {
                clean(rendered);
                var decoded=ImageIO.read(new ByteArrayInputStream(rendered));
                check(decoded.getWidth()==16 && decoded.getHeight()==12);
            }
            stage="larger responsive variants";
            for(int width:List.of(1280,1920)) {
                String url=variants.get(width);
                check(url.contains("w_"+width+"/v"+version+"/"+id));
                var larger=fetch(url,accept);
                check(larger.statusCode()==200 &&
                    larger.headers().firstValue("Content-Type").orElse("").startsWith("image/webp"));
                clean(larger.body());
            }
            stage="private avatar";
            String avatar=reserve("avatar");
            stage="private avatar upload";
            MediaProvider.Verified saved;
            try { saved=media.upload(avatar,normalized); }
            catch(RuntimeException ambiguous) {
                long observed=remoteVersion(avatar);
                if(observed>0) created(avatar,observed);
                throw ambiguous;
            }
            created(avatar,saved.version());
            stage="private avatar variants";
            check(media.variants(avatar,saved.version(),"AVATAR").isEmpty());
            stage="private avatar unsigned denial";
            denied(cdn+"authenticated/v"+saved.version()+"/"+avatar+".jpg");
            stage="private avatar signed fetch";
            clean(media.avatar(avatar,saved.version()));
            passed=true;
        } catch(Exception failure) {
            // Provider errors may contain signed request values. Report only a fixed stage.
        } finally {
            boolean removed=true;
            for(String id:createdVersions.keySet()) {
                try { cleanAsset(id,createdVersions.get(id)); }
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
