package com.gullygroom.operations;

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
            .containsEntry("allowed_formats","jpg").doesNotContainValue(media.secret);
        assertThat(grant.fields().get("signature")).isEqualTo("f8534437ccb52c475addf8c453ba045c45260a6aa014e475a3f67a01bf7f3b68");
        assertThat(grant.toString()).doesNotContain(grant.fields().get("signature"));
        assertThat(media.variants("gg_example",123,"AVATAR")).isEmpty();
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
