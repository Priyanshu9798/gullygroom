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

// Only ciphertext reaches authenticated raw storage. Never reuse a public photo preset.
@Component
class DocumentVault {
    private final CloudinaryMedia cloud;
    @Value("${DOCUMENT_STORAGE_ENABLED:false}") boolean enabled;
    @Value("${DOCUMENT_AES_KEY_BASE64:}") String key;
    DocumentVault(Optional<CloudinaryMedia> cloud) { this.cloud=cloud.orElse(null); }

    String provider() { check(); return cloud.name(); }
    long put(String id,byte[] data) { return cloud.putDocument(id,crypt(id,data,true)); }
    byte[] read(String id,long version) {
        check();
        return crypt(id,cloud.getDocument(id,version),false);
    }
    private void check() {
        if(!enabled || cloud==null || !cloud.configured()) throw unavailable();
    }
    private ServiceUnavailableException unavailable() {
        return new ServiceUnavailableException("Document storage unavailable.");
    }
    byte[] crypt(String id,byte[] input,boolean seal) {
        check();
        try {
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
