package com.gullygroom.operations;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.*;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;
import tools.jackson.databind.ObjectMapper;

class CloudinaryMediaTest {
    @Test void restrictCleanupToConfirmedRunAndVersion() {
        String run="gg_accept_"+java.util.UUID.randomUUID();
        assertThat(CloudinaryStagingAcceptance.mayRemove(run,run+"_cover",12,12)).isTrue();
        assertThat(CloudinaryStagingAcceptance.mayRemove(run,run+"_avatar",12,13)).isFalse();
        assertThat(CloudinaryStagingAcceptance.mayRemove(run,run+"_cover",0,0)).isFalse();
        assertThat(CloudinaryStagingAcceptance.mayRemove(run,run+"_other",12,12)).isFalse();
        assertThat(CloudinaryStagingAcceptance.mayRemove(run,"gg_accept_old_cover",12,12)).isFalse();
    }

    @Test void ambiguousDeleteRechecksVersionBeforeRetry() throws Exception {
        class Simulated extends CloudinaryStagingAcceptance {
            int attempts;
            final java.util.Queue<Long> versions=new java.util.ArrayDeque<>();
            @Override long remoteVersion(String id) {return versions.remove();}
            @Override void destroy(String id) {attempts++; throw new IllegalStateException();}
            @Override void record(String id,String action,long version) {}
        }
        var done=new Simulated();
        done.versions.addAll(java.util.List.of(7L,0L));
        done.cleanAsset(done.run+"_cover",7);
        assertThat(done.attempts).isOne();
        var changed=new Simulated();
        changed.versions.addAll(java.util.List.of(7L,7L,8L));
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> changed.cleanAsset(changed.run+"_avatar",7))
            .isInstanceOf(IllegalStateException.class);
        assertThat(changed.attempts).isOne();
        var retry=new Simulated();
        retry.versions.addAll(java.util.List.of(7L,7L,7L,0L));
        retry.cleanAsset(retry.run+"_cover",7);
        assertThat(retry.attempts).isEqualTo(2);
    }

    @Test void documentCiphertextBoundToIdentity() {
        var storage=new StratusDocumentStorage(new ObjectMapper(),Clock.systemUTC());
        storage.enabled=true; storage.bucketUrl="https://fixture.example"; storage.bucket="fixture";
        storage.api="https://api.fixture.example"; storage.tokenUrl="https://auth.fixture.example/token";
        storage.project="1"; storage.organization="1"; storage.clientId="x";
        storage.clientSecret="x"; storage.refreshToken="x";
        var vault=new DocumentVault(java.util.Optional.empty(),java.util.Optional.of(storage));
        byte[] data={1,2,3};
        rejected(()->vault.crypt("doc",data,true));
        vault.enabled=true;
        vault.key=java.util.Base64.getEncoder().encodeToString(new byte[32]);
        var sealed=vault.crypt("doc",data,true);
        assertThat(vault.crypt("doc",sealed,false)).isEqualTo(data);
        rejected(()->vault.crypt("other",sealed,false));
        sealed[13]^=1;
        rejected(()->vault.crypt("doc",sealed,false));
    }

    @Test void legacyCloudinaryCipherUsesKeyWithoutEnablingDocumentAccess() {
        var cloud=new CloudinaryMedia(new ObjectMapper(),Clock.systemUTC());
        cloud.cloud="fixture"; cloud.key="123"; cloud.secret="test";
        var vault=new DocumentVault(java.util.Optional.of(cloud),java.util.Optional.empty());
        vault.key=java.util.Base64.getEncoder().encodeToString(new byte[32]);
        byte[] plain="legacy fixture".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        byte[] sealed=vault.crypt("gg_doc_00000000-0000-0000-0000-000000000001.bin",plain,true);
        assertThat(vault.crypt("gg_doc_00000000-0000-0000-0000-000000000001.bin",sealed,false)).isEqualTo(plain);
        assertThatThrownBy(()->vault.read(cloud.name(),"gg_doc_00000000-0000-0000-0000-000000000001.bin",1))
            .isInstanceOf(RuntimeException.class);
    }

    @Test void stagingExcludesProduction() {
        assertThat(CloudinaryStagingAcceptance.isolated("live","LIVE","approved:live")).isFalse();
        assertThat(CloudinaryStagingAcceptance.isolated("stage",null,"approved:stage")).isFalse();
        assertThat(CloudinaryStagingAcceptance.isolated("stage","live","approved:other")).isFalse();
        assertThat(CloudinaryStagingAcceptance.isolated("stage","live","approved:stage")).isTrue();
    }

    @Test void boundedBodies() throws Exception {
        var server=com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/",x->{
            try(x) {
                x.getResponseHeaders().set("Content-Type","image/jpeg");
                x.sendResponseHeaders(200,0);
                x.getResponseBody().write(new byte[20]);
                if(x.getRequestURI().getPath().equals("/slow")) {
                    try { Thread.sleep(300); } catch(InterruptedException e) { Thread.currentThread().interrupt(); }
                }
            }
        });
        server.start();
        String url="http://127.0.0.1:"+server.getAddress().getPort();
        var req=java.net.http.HttpRequest.newBuilder(java.net.URI.create(url)).timeout(java.time.Duration.ofSeconds(2));
        try {
            assertThat(CloudinaryMedia.fetch(req,"image/jpeg",20)).hasSize(20);
            rejected(()->CloudinaryMedia.fetch(req,"image/jpeg",19));
            rejected(()->CloudinaryMedia.fetch(req,"application/json",20));
            Thread.currentThread().interrupt();
            try { rejected(()->CloudinaryMedia.fetch(req,"image/jpeg",20)); }
            finally { Thread.interrupted(); }
            rejected(()->CloudinaryMedia.fetch(req.uri(java.net.URI.create(url+"/slow"))
                .timeout(java.time.Duration.ofMillis(100)),"image/jpeg",20));
        } finally { server.stop(0); }
        rejected(()->CloudinaryMedia.fetch(req,"image/jpeg",20));
    }
    private void rejected(org.assertj.core.api.ThrowableAssert.ThrowingCallable op) {
        org.assertj.core.api.Assertions.assertThatThrownBy(op)
            .isInstanceOf(com.gullygroom.common.exception.ServiceUnavailableException.class);
    }

    @Test void deliveryMatchesOfficialNodeSdk() throws Exception {
        var media=new CloudinaryMedia(new ObjectMapper(),Clock.systemUTC());
        media.cloud="example"; media.key="123"; media.secret="test-only";
        media.delivery=true; media.ingestion=false; media.cleanup=false;
        try(var stream=getClass().getResourceAsStream("/media/cloudinary-vectors.json")) {
            var vectors=new ObjectMapper().readTree(stream);
            var cover=media.delivery("gg_example",123,"COVER",800,600);
            assertThat(cover.jpeg()).isEqualTo(vectors.path("jpeg").asString());
            assertThat(cover.webp().get(640)).isEqualTo(vectors.path("webp").asString());
            assertThat(media.variants("gg_example",124,"COVER").get(320)).isEqualTo(vectors.path("version").asString());
            assertThat(media.variants("gg_example",123,"BARBER").get(256)).isEqualTo(vectors.path("square").asString());
            assertThat(media.signedDelivery("image","c_fill,f_jpg,g_auto,h_256,q_auto:good,w_256","gg_example",123))
                .isEqualTo(vectors.path("avatar").asString());
            assertThat(media.signedDelivery("raw","","gg_doc_example.bin",123)).isEqualTo(vectors.path("raw").asString());
        }
        rejected(()->media.grant("gg_example",Instant.now()));
        rejected(()->media.delete("gg_example"));
        media.delivery=false;
        rejected(()->media.avatar("gg_example",123));
    }

    @Test void configuredDeliveryWithoutIngestionAndNoAnonymousOverride() {
        var m=new CloudinaryMedia(new ObjectMapper(),Clock.systemUTC());
        m.cloud="example"; m.key="123"; m.secret="fixture"; m.preset="";
        assertThat(m.enabled()).isFalse();
        assertThat(m.deliveryEnabled()).isTrue();
        assertThat(m.cleanupEnabled()).isFalse();
        assertThat(m.variants("gg_example",1,"GALLERY")).isNotEmpty();
        m.cleanup=true;
        assertThat(m.cleanupEnabled()).isTrue();
        m.delivery=false;
        assertThat(m.variants("gg_example",1,"GALLERY")).isEmpty();
        assertThat(m.enabled()).isFalse();
        assertThat(m.cleanupEnabled()).isTrue();
        rejected(()->m.providerObject("""
            {"access_control":[{"access_type":"anonymous"}]}
            """.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        rejected(()->m.providerObject("broken".getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        assertThat(m.providerObject("{}".getBytes(java.nio.charset.StandardCharsets.UTF_8)).isObject()).isTrue();
    }

    @Test void independentCapabilities() {
        for(int mask=0;mask<8;mask++) {
            var m=new CloudinaryMedia(new ObjectMapper(),Clock.systemUTC());
            m.cloud="example"; m.key="123"; m.secret="fixture"; m.preset="signed";
            m.ingestion=(mask&1)!=0; m.delivery=(mask&2)!=0; m.cleanup=(mask&4)!=0;
            assertThat(m.enabled()).isEqualTo(m.ingestion);
            assertThat(m.cleanupEnabled()).isEqualTo(m.cleanup);
            assertThat(m.variants("asset",1,"COVER").isEmpty()).isEqualTo(!m.delivery);
            assertThat(m.variants("asset",1,"REVIEW")).isEmpty();
            m.secret="";
            assertThat(m.enabled() || m.deliveryEnabled() || m.cleanupEnabled()).isFalse();
        }
    }

    @Test void restrictedGrantAndDeliveryWithoutNetwork() {
        var clock=Clock.fixed(Instant.ofEpochSecond(1700000000),ZoneOffset.UTC);
        var media=new CloudinaryMedia(new ObjectMapper(),clock);
        media.cloud="example";
        media.key="123";
        media.secret="test-only";
        media.preset="signed";
        assertThat(media.enabled()).isFalse();
        media.ingestion=true;
        var grant=media.grant("gg_example",clock.instant().plusSeconds(300));
        assertThat(grant.endpoint()).isEqualTo("https://api.cloudinary.com/v1_1/example/image/upload");
        assertThat(MediaLibrary.Ticket.class.getRecordComponents()).extracting(java.lang.reflect.RecordComponent::getName)
            .containsExactly("id","expires");
        assertThat(grant.fields()).containsEntry("timestamp","1699996700")
            .containsEntry("overwrite","false").containsEntry("type","authenticated")
            .containsEntry("allowed_formats","jpg").containsEntry("access_control","[]").doesNotContainValue(media.secret);
        assertThat(grant.fields().get("signature")).isEqualTo("de8b63cc3152cdce0ba1a327ea71e019119cbecc35c6bf4905f8b8f232bbab7f");
        assertThat(grant.toString()).doesNotContain(grant.fields().get("signature"));
        assertThat(media.variants("gg_example",123,"AVATAR")).isEmpty();
        var tiny=media.delivery("small",1,"COVER",60,90);
        assertThat(tiny.webp()).containsOnlyKeys(60);
        assertThat(tiny.jpeg()).contains("f_jpg");
        assertThat(media.delivery("portrait",2,"COVER",720,1280).webp()).containsOnlyKeys(320,640,720);
        assertThat(media.delivery("small",1,"BARBER",90,60).webp().get(60)).contains("w_60");
        var cover=media.variants("gg_example",123,"COVER");
        assertThat(cover).containsOnlyKeys(320,640,1280,1920);
        assertThat(cover.get(640)).contains("/authenticated/s--","f_webp","w_640/v123/gg_example");
        assertThat(cover.get(320)).contains("f_jpg","w_320/v123/gg_example");
        for(String kind:java.util.List.of("BARBER","PORTFOLIO","SERVICE","GALLERY","COVER")) {
            var variants=media.variants("gg_example",123,kind);
            assertThat(variants.values()).allMatch(url->!url.contains("f_auto"));
            assertThat(variants.values().stream().filter(url->url.contains("f_jpg")).count()).isOne();
            assertThat(variants.values()).anyMatch(url->url.contains("f_webp"));
        }
    }
}
