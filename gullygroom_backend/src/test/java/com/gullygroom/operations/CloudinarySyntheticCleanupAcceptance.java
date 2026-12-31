package com.gullygroom.operations;

import java.net.URI;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

/** Opt-in recovery of one exact ledgered synthetic avatar after an ambiguous upload. */
class CloudinarySyntheticCleanupAcceptance {
    @Test void cleanupExactAvatar() throws Exception {
        if (!"true".equals(System.getProperty("gg.accept.synthetic.cleanup"))) throw new IllegalStateException("Opt-in required");
        String id=System.getenv("GG_SYNTHETIC_OBJECT_ID");
        if (id==null || !id.matches("gg_accept_[0-9a-f-]{36}_avatar")) throw new IllegalStateException("Not a synthetic avatar");
        String cloud=System.getenv("MEDIA_CLOUD"), key=System.getenv("MEDIA_API_KEY"), secret=System.getenv("MEDIA_API_SECRET");
        if (cloud==null || !cloud.matches("[A-Za-z0-9_-]{1,64}") || key==null || secret==null) throw new IllegalStateException("Missing Development provider configuration");
        var media=new CloudinaryMedia(new ObjectMapper(),Clock.systemUTC());
        media.cloud=cloud; media.key=key; media.secret=secret; media.cleanup=true;
        String basic=Base64.getEncoder().encodeToString((key+":"+secret).getBytes(StandardCharsets.UTF_8));
        var http=HttpClient.newHttpClient();
        String endpoint="https://api.cloudinary.com/v1_1/"+cloud+"/resources/image/authenticated/"+id;
        for(int attempt=0;attempt<3;attempt++) {
            var response=http.send(HttpRequest.newBuilder(URI.create(endpoint)).timeout(Duration.ofSeconds(8))
                .header("Authorization","Basic "+basic).GET().build(),HttpResponse.BodyHandlers.ofByteArray());
            if(response.statusCode()==404) return;
            if(response.statusCode()!=200) throw new IllegalStateException("Synthetic lookup failed: HTTP "+response.statusCode());
            var asset=new ObjectMapper().readTree(response.body());
            if(!id.equals(asset.path("public_id").asString()) || asset.path("version").asLong()<=0) throw new IllegalStateException("Synthetic identity mismatch");
            media.delete(id);
            Thread.sleep(1000);
        }
        throw new IllegalStateException("Synthetic avatar absence not confirmed");
    }
}
