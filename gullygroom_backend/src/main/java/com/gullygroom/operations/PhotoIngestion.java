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
        if(!slot.tryAcquire()) throw new ServiceUnavailableException("Photo processor busy. Retry later.");
        Process child=null;
        try {
            byte[] raw=input.readNBytes(limit+1);
            if(raw.length>limit || raw.length==0) throw invalid();
            Process proc=child=decoder(edge,pixels).start();
            var exchange=new FutureTask<byte[]>(()->{
                try(var out=proc.getOutputStream()) { out.write(raw); }
                try(var in=proc.getInputStream()) { return in.readNBytes(limit+1); }
            });
            Thread.startVirtualThread(exchange);
            byte[] clean=exchange.get(10,TimeUnit.SECONDS);
            if(clean.length==0 || clean.length>limit || !proc.waitFor(1,TimeUnit.SECONDS) || proc.exitValue()!=0)
                throw invalid();
            return clean;
        } catch(InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ServiceUnavailableException("Photo processing interrupted.");
        } catch(IOException e) {
            throw new ServiceUnavailableException("Photo processing unavailable.");
        } catch(ExecutionException | TimeoutException e) { throw invalid(); }
        finally {
            if(child!=null && child.isAlive()) {
                // Termination is asynchronous. Keep admission closed until the OS confirms exit.
                child.onExit().thenRun(slot::release);
                child.destroyForcibly();
            } else slot.release();
        }
    }

    private static BusinessRuleException invalid() {
        return new BusinessRuleException("Choose a still JPEG, PNG or WebP within the image limits.");
    }
}
