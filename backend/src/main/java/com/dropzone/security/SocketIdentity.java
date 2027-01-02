package com.dropzone.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.Principal;
import java.util.UUID;

/** Each upgrade gets its own public STOMP user name, even across tabs of one user. */
public final class SocketIdentity implements Principal {
    private final String name = UUID.randomUUID().toString();
    private final UUID session;
    private final byte[] expected;

    SocketIdentity(UUID session, String csrf) {
        this.session = session;
        expected = csrf.getBytes(StandardCharsets.US_ASCII);
    }

    @Override
    public String getName() {
        return name;
    }

    public UUID session() {
        return session;
    }

    public boolean accepts(String value) {
        return value != null && value.length() == expected.length
                && MessageDigest.isEqual(expected, value.getBytes(StandardCharsets.US_ASCII));
    }
}
