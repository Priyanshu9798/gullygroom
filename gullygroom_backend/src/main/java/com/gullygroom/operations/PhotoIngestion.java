package com.gullygroom.operations;

import com.gullygroom.common.exception.*;
import java.io.*;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.*;
import org.springframework.stereotype.Component;

@Component
class PhotoIngestion {
    private final Semaphore slot=new Semaphore(1);

    static ProcessBuilder decoder(int edge,long pixels) {
        String cp=System.getProperty("java.class.path");
        String main=PhotoDecoder.class.getName();
        var args=new ArrayList<>(List.of(Path.of(System.getProperty("java.home"),"bin","java").toString(),
            "-Xmx256m","-XX:ActiveProcessorCount=1","-Djava.awt.headless=true","-cp",cp));
        if(PhotoDecoder.class.getClassLoader().getClass().getName().contains("LaunchedClassLoader")) {
            args.add("-Dloader.main="+main);
            args.add("org.springframework.boot.loader.launch.PropertiesLauncher");
        } else args.add(main);
        args.add(Integer.toString(edge));
        args.add(Long.toString(pixels));
        var builder=new ProcessBuilder(args).redirectError(ProcessBuilder.Redirect.DISCARD);
        builder.environment().keySet().removeIf(k->!Set.of("SystemRoot","SYSTEMROOT","WINDIR","TEMP","TMP").contains(k));
        return builder;
    }

    byte[] sanitize(InputStream input,int limit,int edge,long pixels) {
        if(!slot.tryAcquire()) throw new ServiceUnavailableException(ErrorCode.PHOTO_PROCESSOR_BUSY,"Photo processor busy. Retry later.");
        Process child=null;
        try {
            byte[] raw;
            try { raw=input.readNBytes(limit+1); }
            catch(IOException e) { throw new BusinessRuleException(ErrorCode.PHOTO_BODY_INVALID,"Photo upload was incomplete or expired."); }
            if(raw.length>limit) throw new BusinessRuleException(ErrorCode.PHOTO_INPUT_LIMIT,"Photo exceeds the upload limit.");
            if(raw.length==0) throw invalid();
            Process proc=child=decoder(edge,pixels).start();
            var exchange=new FutureTask<byte[]>(()->{
                try(var out=proc.getOutputStream()) { out.write(raw); }
                try(var in=proc.getInputStream()) { return in.readNBytes(limit+1); }
            });
            Thread.startVirtualThread(exchange);
            byte[] clean=exchange.get(10,TimeUnit.SECONDS);
            if(clean.length>limit) throw new BusinessRuleException(ErrorCode.PHOTO_OUTPUT_LIMIT,
                "The processed JPEG is too large. Choose a smaller photo.");
            if(!proc.waitFor(1,TimeUnit.SECONDS)) throw timeout();
            switch(proc.exitValue()) {
                case 0 -> { if(clean.length==0) throw unavailable(); }
                case PhotoDecoder.MALFORMED -> throw invalid();
                case PhotoDecoder.UNSUPPORTED -> throw new BusinessRuleException(ErrorCode.PHOTO_CONTAINER,
                    "Choose a JPEG, PNG or WebP file.");
                case PhotoDecoder.ANIMATION -> throw new BusinessRuleException(ErrorCode.PHOTO_ANIMATED,
                    "Choose a still photo without multiple frames.");
                case PhotoDecoder.DIMENSIONS -> throw new BusinessRuleException(ErrorCode.PHOTO_DIMENSIONS,
                    "The photo exceeds the pixel or edge limit.");
                default -> throw unavailable();
            }
            return clean;
        } catch(InterruptedException e) {
            Thread.currentThread().interrupt();
            throw unavailable();
        } catch(IOException | ExecutionException e) { throw unavailable(); }
        catch(TimeoutException e) { throw timeout(); }
        finally {
            if(child==null || !child.isAlive()) slot.release();
            else {
                try {
                    child.destroyForcibly();
                    if(child.waitFor(1,TimeUnit.SECONDS)) slot.release();
                    else child.onExit().thenRun(slot::release);
                } catch(InterruptedException e) {
                    Thread.currentThread().interrupt();
                    child.onExit().thenRun(slot::release);
                } catch(RuntimeException e) {
                    child.onExit().thenRun(slot::release);
                }
            }
        }
    }

    private static BusinessRuleException invalid() {
        return new BusinessRuleException(ErrorCode.PHOTO_MALFORMED,"The photo is empty, damaged or incomplete.");
    }
    private static ServiceUnavailableException unavailable() {
        return new ServiceUnavailableException(ErrorCode.PHOTO_DECODER_UNAVAILABLE,"Photo processing unavailable. Retry later.");
    }
    private static ServiceUnavailableException timeout() {
        return new ServiceUnavailableException(ErrorCode.PHOTO_DECODER_TIMEOUT,"Photo processing timed out. Retry later.");
    }
}
