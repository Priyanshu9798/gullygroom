package com.gullygroom.operations;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
import com.gullygroom.common.exception.BusinessRuleException;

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
