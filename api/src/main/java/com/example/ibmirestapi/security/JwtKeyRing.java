package com.example.ibmirestapi.security;

import java.security.KeyPair;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * All RSA keys the API knows about, indexed by JWS key id ({@code kid}).
 *
 * <p>The active kid signs new tokens while every kid in the ring stays valid
 * for verification, so rotating the active key does not invalidate tokens
 * issued with an older one.
 */
public class JwtKeyRing {

    public static final String DEFAULT_KID = "default";

    private final String activeKid;
    private final Map<String, KeyPair> keys;

    public JwtKeyRing(String activeKid, Map<String, KeyPair> keys) {
        this.activeKid = activeKid;
        this.keys = Collections.unmodifiableMap(new LinkedHashMap<>(keys));
    }

    public String getActiveKid() {
        return activeKid;
    }

    public Map<String, KeyPair> getKeys() {
        return keys;
    }

    public KeyPair getActiveKey() {
        return keys.get(activeKid);
    }

    public KeyPair getKey(String kid) {
        return keys.get(kid);
    }
}
