package com.dropzone.session.service;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;

@Component
public final class SessionTokens {
    private static final Base64.Encoder ENCODER = Base64.getUrlEncoder().withoutPadding();
    private final SecureRandom random = new SecureRandom();
    private final SecretKeySpec csrfKey;
    private final boolean secure;

    public SessionTokens(@Value("${dropzone.secure-cookie:true}") boolean secure) {
        this.secure = secure;
        byte[] key = new byte[32];
        random.nextBytes(key);
        csrfKey = new SecretKeySpec(key, "HmacSHA256");
    }

    public String cookieName() {
        return secure ? "__Host-dz" : "dz-dev";
    }

    public String read(HttpServletRequest request) {
        String token = null;
        if (request.getCookies() != null) {
            for (Cookie cookie : request.getCookies()) {
                if (cookieName().equals(cookie.getName())) {
                    if (token != null) {
                        return null;
                    }
                    token = cookie.getValue();
                }
            }
        }
        return token;
    }

    public String cookie(String token) {
        return ResponseCookie.from(cookieName(), token).httpOnly(true).secure(secure)
                .sameSite("Lax").path("/").maxAge(Duration.ofHours(24)).build().toString();
    }

    public String generate() {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        return ENCODER.encodeToString(bytes);
    }

    public byte[] digest(String token) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.US_ASCII));
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException(ex);
        }
    }

    public String csrf(String token) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(csrfKey);
            return ENCODER.encodeToString(mac.doFinal(token.getBytes(StandardCharsets.US_ASCII)));
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException(ex);
        }
    }

    public boolean validCsrf(String token, String supplied) {
        return supplied != null && supplied.length() == 43 && MessageDigest.isEqual(
                csrf(token).getBytes(StandardCharsets.US_ASCII), supplied.getBytes(StandardCharsets.US_ASCII));
    }
}
