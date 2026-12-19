package com.gullygroom.operations;

import java.time.*;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;
import tools.jackson.databind.ObjectMapper;

class CloudinaryMediaTest {
    @Test void restrictedGrantAndDeliveryWithoutNetwork() {
        var clock=Clock.fixed(Instant.ofEpochSecond(1700000000),ZoneOffset.UTC);
        var media=new CloudinaryMedia(new ObjectMapper(),clock);
        media.cloud="example";
        media.key="123";
        media.secret="test-only";
        media.preset="signed";
        var grant=media.grant("gg_example",clock.instant().plusSeconds(300));
        assertThat(grant.fields()).containsEntry("timestamp","1699996700")
            .containsEntry("overwrite","false").containsEntry("type","authenticated")
            .containsEntry("allowed_formats","jpg,jpeg,png,webp").doesNotContainValue(media.secret);
        assertThat(grant.fields().get("signature")).hasSize(64);
        assertThat(grant.toString()).doesNotContain(grant.fields().get("signature"));
        assertThat(media.variants("gg_example",123,"AVATAR")).isEmpty();
        var cover=media.variants("gg_example",123,"COVER");
        assertThat(cover).containsOnlyKeys(320,640,1280,1920);
        assertThat(cover.get(640)).contains("/authenticated/s--","f_auto","w_640/v123/gg_example");
    }
}
