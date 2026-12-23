package com.gullygroom.operations;

import java.net.URI;
import java.net.http.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import tools.jackson.databind.ObjectMapper;

/** Manually invoked, read-only acceptance for one pre-existing authenticated asset. */
class CloudinaryDeliveryLiveAcceptance {
    private static final String CLOUD="g3d9ep5u";
    private static final String OBJECT="gg_decd8df9-5113-4bd9-b74c-6c5cc779db68";
    private static final long VERSION=1798021122L;
    private static int requests;

    @Test void fiveBoundedGetsAtMost() throws Exception {
        if(!Boolean.getBoolean("gg.accept.cloudinary.delivery"))
            throw new IllegalStateException("Live delivery acceptance requires explicit opt-in property");
        String cloud=System.getenv("MEDIA_CLOUD"), key=System.getenv("MEDIA_API_KEY"), secret=System.getenv("MEDIA_API_SECRET");
        if(!CLOUD.equals(cloud) || key==null || !key.matches("[0-9]+") || secret==null || secret.isBlank())
            throw new IllegalStateException("Required protected credentials are missing or cloud does not match approval");
        var signer=new CloudinaryMedia(new ObjectMapper(),Clock.systemUTC());
        signer.cloud=cloud; signer.key=key; signer.secret=secret;
        String jpg=signer.signedDelivery("image","c_limit,f_jpg,q_auto:good,w_320",OBJECT,VERSION);
        String webp=signer.signedDelivery("image","c_limit,f_webp,q_auto:good,w_320",OBJECT,VERSION);
        var http=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).followRedirects(HttpClient.Redirect.NEVER).build();
        String chrome="text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,image/apng,*/*;q=0.8";
        probe(http,jpg,"image/jpeg","image/jpeg",true);
        probe(http,webp,"image/webp","image/webp",true);
        probe(http,jpg,chrome,"image/jpeg",true);
        probe(http,webp,chrome,"image/webp",true);
        int marker=jpg.indexOf("/s--");
        int end=jpg.indexOf("--/",marker+3);
        if(marker<0 || end<0) throw new IllegalStateException("Signed path shape unexpected; no invalid-signature request sent");
        String signature=jpg.substring(marker+4,end);
        char replacement=signature.charAt(0)=='A'?'B':'A';
        String invalid=jpg.substring(0,marker+4)+replacement+signature.substring(1)+jpg.substring(end);
        probe(http,invalid,"image/jpeg","",false);
    }

    private static void probe(HttpClient http,String url,String accept,String expectedMime,boolean success) throws Exception {
        if(requests>=5) throw new IllegalStateException("Five-request limit reached");
        var request=HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(15)).header("Accept",accept).GET().build();
        long start=System.nanoTime(); requests++;
        var response=http.send(request,HttpResponse.BodyHandlers.ofByteArray());
        long millis=TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-start);
        String mime=response.headers().firstValue("Content-Type").orElse("").split(";",2)[0].trim().toLowerCase(Locale.ROOT);
        String error=response.headers().firstValue("x-cld-error").orElse("");
        byte[] bytes=response.body();
        System.out.printf("probe=%d status=%d contentType=%s bytes=%d elapsedMs=%d xCldError=%s%n",requests,response.statusCode(),safe(mime),bytes.length,millis,safe(error));
        if(response.statusCode()/100==3) throw new IllegalStateException("Redirect received; stopped without following");
        if(success && (response.statusCode()!=200 || !mime.equals(expectedMime) || !magic(bytes,expectedMime)))
            throw new IllegalStateException("Unexpected delivery response or byte format; stopped");
        if(!success && response.statusCode()!=401 && response.statusCode()!=403 && response.statusCode()!=404)
            throw new IllegalStateException("Invalid signature was not denied as expected; stopped");
    }
    private static boolean magic(byte[] b,String mime) {
        if(mime.equals("image/jpeg")) return b.length>=3 && (b[0]&255)==255 && (b[1]&255)==216 && (b[2]&255)==255;
        return mime.equals("image/webp") && b.length>=12 && b[0]=='R'&&b[1]=='I'&&b[2]=='F'&&b[3]=='F'&&b[8]=='W'&&b[9]=='E'&&b[10]=='B'&&b[11]=='P';
    }
    private static String safe(String value) { return value.replaceAll("[^A-Za-z0-9._:/ -]","?").replaceAll("https?://[^ ]+","[redacted]"); }
}
