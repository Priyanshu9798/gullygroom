package com.gullygroom.operations;

import java.time.Instant;
import java.util.Map;

interface MediaProvider {
    record Grant(String endpoint, Map<String,String> fields) {
        @Override public String toString() { return "Grant[redacted]"; }
    }
    record Verified(String key, String format, int width, int height, long bytes, long version) {}

    String name();
    boolean enabled();
    Grant grant(String key, Instant expires);
    Verified inspect(String key);
    Map<Integer,String> variants(String key, long version, String kind);
    byte[] avatar(String key, long version);
    void delete(String key);
}
