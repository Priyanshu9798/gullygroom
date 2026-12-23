package com.gullygroom.operations;

import static org.assertj.core.api.Assertions.*;
import java.net.*;
import java.net.http.*;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import tools.jackson.databind.ObjectMapper;

/** Opt-in acceptance against the explicitly approved Development staging bucket only. */
@EnabledIfSystemProperty(named="gg.accept.stratus",matches="true")
class StratusStagingAcceptance {
    @Test void encryptedPrivateLifecycle() throws Exception {
        Map<String,String> env=System.getenv();
        require(env,"STRATUS_ENABLED","true");
        require(env,"STRATUS_ENVIRONMENT","Development");
        require(env,"STRATUS_BUCKET","gullygroom-documents-staging");
        require(env,"STRATUS_BUCKET_URL","https://gullygroom-documents-staging-development.zohostratus.in");
        StratusDocumentStorage storage=new StratusDocumentStorage(new ObjectMapper(),Clock.systemUTC());
        storage.enabled=true; storage.bucket=env.get("STRATUS_BUCKET"); storage.bucketUrl=env.get("STRATUS_BUCKET_URL");
        storage.project=need(env,"STRATUS_PROJECT_ID"); storage.organization=need(env,"STRATUS_ORG_ID");
        storage.environment="Development"; storage.api=env.getOrDefault("STRATUS_API","https://api.catalyst.zoho.in");
        storage.tokenUrl=env.getOrDefault("STRATUS_TOKEN_URL","https://accounts.zoho.in/oauth/v2/token");
        storage.clientId=need(env,"STRATUS_CLIENT_ID"); storage.clientSecret=need(env,"STRATUS_CLIENT_SECRET");
        storage.refreshToken=need(env,"STRATUS_REFRESH_TOKEN");
        DocumentVault vault=new DocumentVault(Optional.empty(),Optional.of(storage)); vault.enabled=true;
        vault.key=need(env,"DOCUMENT_AES_KEY_BASE64");
        String id="gg_doc_"+UUID.randomUUID()+".bin"; byte[] plain="synthetic Stratus acceptance document".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        try {
            long version=vault.put(id,plain);
            assertThat(vault.read(id,version)).isEqualTo(plain);
            var anonymous=HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build()
                .send(HttpRequest.newBuilder(URI.create(storage.bucketUrl+"/"+URLEncoder.encode(id,java.nio.charset.StandardCharsets.UTF_8))).timeout(Duration.ofSeconds(10)).GET().build(),HttpResponse.BodyHandlers.discarding());
            assertThat(anonymous.statusCode()).isEqualTo(403);
            storage.delete(id);
            boolean absent=false; long until=System.nanoTime()+Duration.ofSeconds(90).toNanos();
            while(System.nanoTime()<until) {
                try { if(!storage.exists(id,version)) { absent=true; break; } }
                catch(RuntimeException ignored) { /* bounded transient provider retry */ }
                Thread.sleep(2000);
            }
            assertThat(absent).isTrue();
        } finally {
            try { if(storage.exists(id,1)) storage.delete(id); } catch(RuntimeException ignored) { }
        }
    }
    private static String need(Map<String,String> env,String key) {
        String value=env.get(key); if(value==null || value.isBlank()) throw new IllegalStateException("Missing environment variable: "+key); return value;
    }
    private static void require(Map<String,String> env,String key,String expected) {
        if(!expected.equals(need(env,key))) throw new IllegalStateException("Refusing non-approved Stratus staging target.");
    }
}
