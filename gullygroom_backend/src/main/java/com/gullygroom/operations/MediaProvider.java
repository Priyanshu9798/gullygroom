package com.gullygroom.operations;

import java.util.Map;

interface MediaProvider {
    record Grant(String endpoint, Map<String,String> fields) {
        @Override public String toString() { return "Grant[redacted]"; }
    }
    record Verified(String key, String format, int width, int height, long bytes, long version) {}

    String name();
    boolean enabled(); // upload admission
    default boolean deliveryEnabled() { return enabled(); }
    default boolean cleanupEnabled() { return enabled(); }
    Verified upload(String key, byte[] jpeg);
    Map<Integer,String> variants(String key, long version, String kind);
    MediaLibrary.Delivery delivery(String key,long version,String kind,int width,int height);
    byte[] avatar(String key, long version);
    void delete(String key);
}
