package com.gullygroom.operations;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
import com.gullygroom.common.exception.*;

class PhotoIngestionTest {
    static byte[] fixture(String name) throws IOException {
        try(var in=PhotoIngestionTest.class.getResourceAsStream("/media/"+name)) {
            return Objects.requireNonNull(in).readAllBytes();
        }
    }

    @Test void stillOnlyWithCleanMetadata() throws Exception {
        assertThat(new String(fixture("gps.jpg"),StandardCharsets.ISO_8859_1)).contains("Exif");
        for(String name:List.of("gps.jpg","still.png","still.webp")) {
            var out=new ByteArrayOutputStream();
            PhotoDecoder.convert(fixture(name),6000,20_000_000,out);
            assertThat(out.toString(StandardCharsets.ISO_8859_1)).doesNotContain("Exif","Synthetic only","xmp");
            var image=ImageIO.read(new ByteArrayInputStream(out.toByteArray()));
            assertThat(image.getWidth()).isEqualTo(16);
            assertThat(image.getHeight()).isEqualTo(12);
        }
    }

    @Test void rejectsAnimationAndInvalidSources() throws Exception {
        for(byte[] bytes:List.of(fixture("animated.png"),fixture("animated.webp"),
            "https://example.invalid/path/to/image.jpg".getBytes(),
            "<svg xmlns='http://www.w3.org/2000/svg'/>".getBytes(),
            "0000ftypisom000000000000video".getBytes(),new byte[60],Arrays.copyOf(fixture("gps.jpg"),100))) {
            assertThatThrownBy(()->PhotoDecoder.convert(bytes,6000,20_000_000,OutputStream.nullOutputStream()))
                .isInstanceOf(IOException.class);
        }
    }

    @Test void abortedOversizedAndLateBodiesReleaseAdmission() throws Exception {
        var processor=new PhotoIngestion();
        var bytes=fixture("still.png");
        for(var body:List.of(
            MediaController.bounded(new ByteArrayInputStream(bytes),-1,System.nanoTime()),
            MediaController.bounded(new ByteArrayInputStream(bytes),bytes.length+1,System.nanoTime()+1000000000),
            new InputStream(){public int read() throws IOException {throw new IOException();}},
            new ByteArrayInputStream(new byte[5000001]))) {
            assertThatThrownBy(()->processor.sanitize(body,5000000,6000,20000000))
                .isInstanceOf(RuntimeException.class);
        }
        assertThat(processor.sanitize(new ByteArrayInputStream(bytes),5000000,6000,20000000)).isNotEmpty();
    }

    @Test void refusesConcurrentDecodingWithoutQueueing() throws Exception {
        var processor=new PhotoIngestion();
        var started=new java.util.concurrent.CountDownLatch(1);
        var release=new java.util.concurrent.CountDownLatch(1);
        var blocked=new ByteArrayInputStream(fixture("still.png")) {
            @Override public byte[] readNBytes(int len) throws IOException {
                started.countDown();
                try { release.await(10,java.util.concurrent.TimeUnit.SECONDS); }
                catch(InterruptedException e) { throw new IOException(e); }
                return super.readNBytes(len);
            }
        };
        try(var pool=java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor()) {
            var first=pool.submit(()->processor.sanitize(blocked,5000000,6000,20000000));
            try {
                assertThat(started.await(5,java.util.concurrent.TimeUnit.SECONDS)).isTrue();
                assertThatThrownBy(()->processor.sanitize(InputStream.nullInputStream(),5000000,6000,20000000))
                    .isInstanceOf(com.gullygroom.common.exception.ServiceUnavailableException.class);
            } finally { release.countDown(); }
            assertThat(first.get()).isNotEmpty();
        }
    }

    public static class Child {
        public static void main(String[] args) throws Exception {
            System.in.readAllBytes();
            if(args[0].equals("timeout")) Thread.sleep(30000);
            System.exit(3);
        }
    }

    @Test void decoderExitAndTimeoutReleaseTheSlot() throws Exception {
        var processor=new PhotoIngestion();
        byte[] png=fixture("still.png");
        for(String mode:List.of("exit","timeout")) {
            ProcessBuilder child=PhotoIngestion.decoder(6000,20000000);
            var args=child.command();
            args.set(args.size()-3,Child.class.getName());
            args.set(args.size()-2,mode);
            try(var factory=org.mockito.Mockito.mockStatic(PhotoIngestion.class)) {
                factory.when(()->PhotoIngestion.decoder(6000,20000000)).thenReturn(child);
                long start=System.nanoTime();
                assertThatThrownBy(()->processor.sanitize(new ByteArrayInputStream(png),5000000,6000,20000000))
                    .isInstanceOfSatisfying(ServiceUnavailableException.class, ex->{
                        assertThat(ex.getStatus().value()).isEqualTo(503);
                        assertThat(ex.getErrorCode()).isEqualTo(mode.equals("timeout")
                            ? ErrorCode.PHOTO_DECODER_TIMEOUT : ErrorCode.PHOTO_DECODER_UNAVAILABLE);
                    });
                if(mode.equals("timeout")) assertThat(System.nanoTime()-start).isGreaterThanOrEqualTo(9900000000L);
            }
            long deadline=System.nanoTime()+3000000000L;
            while(true) {
                try {
                    assertThat(processor.sanitize(new ByteArrayInputStream(png),5000000,6000,20000000)).isNotEmpty();
                    break;
                } catch(com.gullygroom.common.exception.ServiceUnavailableException busy) {
                    if(System.nanoTime()>=deadline) throw busy;
                    Thread.sleep(25);
                }
            }
        }
    }

    @Test void distinguishesRejectedImages() throws Exception {
        var processor=new PhotoIngestion();
        byte[] png=fixture("still.png");
        record Case(byte[] bytes,int max,int edge,ErrorCode code) {}
        for(var c:List.of(
            new Case(new byte[0],5000,6000,ErrorCode.PHOTO_MALFORMED),
            new Case(Arrays.copyOf(png,26),5000,6000,ErrorCode.PHOTO_MALFORMED),
            new Case(new byte[64],5000,6000,ErrorCode.PHOTO_CONTAINER),
            new Case(fixture("animated.png"),5000000,6000,ErrorCode.PHOTO_ANIMATED),
            new Case(fixture("animated.webp"),5000000,6000,ErrorCode.PHOTO_ANIMATED),
            new Case(png,png.length-1,6000,ErrorCode.PHOTO_INPUT_LIMIT),
            new Case(png,png.length,6000,ErrorCode.PHOTO_OUTPUT_LIMIT),
            new Case(png,5000,15,ErrorCode.PHOTO_DIMENSIONS))) {
            assertThatThrownBy(()->{
                long deadline=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(5);
                while(true) {
                    try {
                        processor.sanitize(new ByteArrayInputStream(c.bytes),c.max,c.edge,20000000);
                        return;
                    } catch(com.gullygroom.common.exception.ServiceUnavailableException busy) {
                        if(busy.getErrorCode()!=ErrorCode.PHOTO_PROCESSOR_BUSY || System.nanoTime()>=deadline) throw busy;
                        Thread.sleep(25);
                    }
                }
            })
                .isInstanceOfSatisfying(BusinessRuleException.class,ex->{
                    assertThat(ex.getStatus().value()).isEqualTo(422);
                    assertThat(ex.getErrorCode()).isEqualTo(c.code);
                });
        }
    }

    @Test void limitsAndProcessBoundary() throws Exception {
        var png=fixture("still.png");
        var processor=new PhotoIngestion();
        assertThatThrownBy(()->processor.sanitize(new ByteArrayInputStream(new byte[5000001]),5000000,6000,20000000))
            .isInstanceOf(BusinessRuleException.class);
        assertThatThrownBy(()->PhotoDecoder.convert(png,15,192,OutputStream.nullOutputStream())).isInstanceOf(IOException.class);
        assertThatThrownBy(()->PhotoDecoder.convert(png,16,191,OutputStream.nullOutputStream())).isInstanceOf(IOException.class);
        var clean=processor.sanitize(new ByteArrayInputStream(png),5000000,16,192);
        assertThat(clean).startsWith((byte)255,(byte)216);
        assertThat(PhotoIngestion.decoder(16,192).environment()).doesNotContainKeys("MEDIA_API_SECRET","DB_PASSWORD","JAVA_TOOL_OPTIONS");
    }
}
