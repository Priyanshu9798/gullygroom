package com.gullygroom.operations;

import com.gullygroom.common.exception.ServiceUnavailableException;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import javax.crypto.Cipher;
import javax.crypto.spec.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

interface DocumentScanner {
    enum Result { PENDING, CLEAN, INFECTED, FAILED, UNAVAILABLE }
    Result scan(byte[] file) throws Exception;
}

interface PrivateDocumentStorage {
    String name();
    long put(String id, byte[] ciphertext);
    byte[] read(String id, long version);
    void delete(String id);
    boolean exists(String id, long version);
}

// Only ciphertext reaches authenticated raw storage. Never reuse a public photo preset.
@Component
class DocumentVault {
    private final CloudinaryMedia cloud;
    private final StratusDocumentStorage stratus;
    @Value("${DOCUMENT_STORAGE_ENABLED:false}") boolean enabled;
    @Value("${DOCUMENT_AES_KEY_BASE64:}") String key;
    DocumentVault(Optional<CloudinaryMedia> cloud, Optional<StratusDocumentStorage> stratus) {
        this.cloud=cloud.orElse(null); this.stratus=stratus.orElse(null);
    }

    String provider() { check(); return stratus.name(); }
    String reconciliationProvider() {
        if(stratus==null || !stratus.configured()) throw unavailable();
        return stratus.name();
    }
    boolean enabled() { return enabled && stratus!=null && stratus.configured(); }
    boolean reconciliationEnabled() { return stratus!=null && stratus.configured(); }
    boolean accessEnabled() { return enabled; }
    boolean purgeEnabled() { return stratus!=null && stratus.configured() || cloud!=null && cloud.configured() && cloud.cleanupEnabled(); }
    long put(String id,byte[] data) { return stratus.put(id,crypt(id,data,true)); }
    byte[] read(String id,long version) {
        check();
        return crypt(id,stratus.read(id,version),false);
    }
    byte[] read(String provider,String id,long version) {
        if(!enabled) throw unavailable();
        if(stratus!=null && stratus.configured() && stratus.name().equals(provider)) return read(id,version);
        if(cloud!=null && cloud.configured() && cloud.name().equals(provider))
            return crypt(id,cloud.getDocument(id,version),false);
        throw unavailable();
    }
    void delete(String id) { check(); stratus.delete(id); }
    boolean exists(String id,long version) { check(); return stratus.exists(id,version); }
    boolean exists(String provider,String id,long version) {
        if(stratus!=null && stratus.configured() && stratus.name().equals(provider)) return stratus.exists(id,version);
        if(cloud!=null && cloud.configured() && cloud.name().equals(provider)) return cloud.documentExists(id,version);
        throw unavailable();
    }
    void delete(String provider,String id) {
        if(stratus!=null && stratus.configured() && stratus.name().equals(provider)) { stratus.delete(id); return; }
        if(cloud!=null && cloud.configured() && cloud.name().equals(provider)) { cloud.deleteDocument(id); return; }
        throw unavailable();
    }
    private void check() {
        if(!enabled || stratus==null || !stratus.configured()) throw unavailable();
    }
    private ServiceUnavailableException unavailable() {
        return new ServiceUnavailableException("Document storage unavailable.");
    }
    byte[] crypt(String id,byte[] input,boolean seal) {
        try {
            if(key==null || key.isBlank() || input==null || id==null || id.isBlank())
                throw unavailable();
            byte[] raw=Base64.getDecoder().decode(key);
            if(raw.length!=32 || input.length>(seal?5000000:5000028) || (!seal && input.length<=28))
                throw unavailable();
            var cipher=Cipher.getInstance("AES/GCM/NoPadding");
            byte[] nonce=new byte[12];
            if(seal) new SecureRandom().nextBytes(nonce);
            else System.arraycopy(input,0,nonce,0,12);
            cipher.init(seal?Cipher.ENCRYPT_MODE:Cipher.DECRYPT_MODE,new SecretKeySpec(raw,"AES"),new GCMParameterSpec(128,nonce));
            cipher.updateAAD(id.getBytes(StandardCharsets.US_ASCII));
            if(!seal) return cipher.doFinal(input,12,input.length-12);
            byte[] result=new byte[input.length+28];
            System.arraycopy(nonce,0,result,0,12);
            cipher.doFinal(input,0,input.length,result,12);
            return result;
        } catch(GeneralSecurityException | IllegalArgumentException e) { throw unavailable(); }
    }
}
