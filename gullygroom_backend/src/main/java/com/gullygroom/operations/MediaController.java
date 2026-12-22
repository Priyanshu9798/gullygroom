package com.gullygroom.operations;

import java.util.*;
import com.gullygroom.common.exception.ErrorCode;
import com.gullygroom.common.exception.BusinessRuleException;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import com.gullygroom.operations.MediaLibrary.*;

@RestController
@RequestMapping("/api/v1")
class MediaController {
    private final MediaLibrary library;
    MediaController(MediaLibrary library) { this.library=library; }

    record Upload(@NotNull Kind kind,Long shop,@Positive long target,long bytes,@NotBlank String format,UUID replace) {}
    record Order(@NotNull Kind kind,Long shop,@Positive long target,@NotNull @Size(max=40) List<@NotNull UUID> ids) {}

    @GetMapping("/media")
    Library list(@RequestParam Kind kind,@RequestParam(required=false) Long shop,@RequestParam long target) {
        return library.list(new Target(kind,shop,target));
    }

    @PostMapping("/media")
    ResponseEntity<Ticket> start(@RequestBody @Valid Upload input) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(library.authorize(
            new Target(input.kind,input.shop,input.target),input.bytes,input.format,input.replace));
    }

    @PostMapping(value="/media/{id}/finish",consumes=MediaType.APPLICATION_OCTET_STREAM_VALUE)
    Item finish(@PathVariable UUID id, jakarta.servlet.http.HttpServletRequest request) throws java.io.IOException {
        if(request.getContentLengthLong()>library.maxBytes)
            throw new BusinessRuleException(ErrorCode.PHOTO_INPUT_LIMIT,"Photo exceeds the upload limit.");
        if(request.getHeader("Content-Encoding")!=null)
            throw new BusinessRuleException(ErrorCode.PHOTO_BODY_INVALID,"Send the original file without content encoding.");
        return library.finish(id,bounded(request.getInputStream(),request.getContentLengthLong(),System.nanoTime()+10_000_000_000L));
    }

    static java.io.InputStream bounded(java.io.InputStream input,long expected,long deadline) {
        // Nginx buffers before proxying and enforces the socket idle timeout.
        return new java.io.FilterInputStream(input) {
            long count;
            @Override public int read(byte[] bytes,int off,int len) throws java.io.IOException {
                int n=super.read(bytes,off,len);
                if(n>0) count+=n;
                if(System.nanoTime()-deadline>=0 || expected>=0 && (count>expected || n<0 && count!=expected))
                    throw new java.io.IOException("Incomplete or expired upload");
                return n;
            }
        };
    }

    @DeleteMapping("/media/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void remove(@PathVariable UUID id) { library.remove(id); }

    @PutMapping("/media/order")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void order(@RequestBody @Valid Order input) {
        library.order(new Target(input.kind,input.shop,input.target),input.ids);
    }

    @GetMapping(value="/media/{id}/avatar",produces="image/jpeg")
    ResponseEntity<byte[]> avatar(@PathVariable UUID id) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore().cachePrivate()).body(library.avatar(id));
    }

    @GetMapping(value="/reviews/queue/{review}/photos/{asset}",produces="image/jpeg")
    ResponseEntity<byte[]> evidence(@PathVariable UUID review,@PathVariable UUID asset) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore().cachePrivate()).body(library.evidence(review,asset));
    }

    @GetMapping(value="/shops/{slug}/review-photos/{id}",produces="image/jpeg")
    ResponseEntity<byte[]> reviewPhoto(@PathVariable String slug,@PathVariable UUID id) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(library.publishedPhoto(id,slug));
    }

    @GetMapping("/shops/{slug}/media")
    List<Item> directory(@PathVariable String slug) { return library.directory(slug); }
}
