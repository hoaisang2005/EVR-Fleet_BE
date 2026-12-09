package com.group7.evr.config;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.group7.evr.entity.User;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Lightweight RFC-7519 HMAC-SHA256 JWT generator & verifier using standard JDK crypto.
 */
@Component
public class JwtTokenService {

    private static final String HMAC_ALG = "HmacSHA256";
    private final ObjectMapper objectMapper = new ObjectMapper();

    private final byte[] secretBytes;
    private final long expirationMs;

    public JwtTokenService(
            @Value("${app.auth.jwt-secret:evr-fleet-dev-secret-key-please-override-in-env-32bytes}") String secret,
            @Value("${app.auth.jwt-expiration-ms:86400000}") long expirationMs) {
        this.secretBytes = secret.getBytes(StandardCharsets.UTF_8);
        this.expirationMs = expirationMs;
    }

    public String generateToken(User user) {
        long nowSeconds = System.currentTimeMillis() / 1000L;
        long expSeconds = (System.currentTimeMillis() + expirationMs) / 1000L;

        Map<String, Object> header = Map.of("alg", "HS256", "typ", "JWT");
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("sub", String.valueOf(user.getUserId()));
        payload.put("email", user.getEmail());
        payload.put("role", user.getRole() != null ? user.getRole().name() : "CUSTOMER");
        payload.put("iat", nowSeconds);
        payload.put("exp", expSeconds);

        try {
            String encodedHeader = base64UrlEncode(objectMapper.writeValueAsBytes(header));
            String encodedPayload = base64UrlEncode(objectMapper.writeValueAsBytes(payload));
            String signingInput = encodedHeader + "." + encodedPayload;
            String signature = base64UrlEncode(sign(signingInput));
            return signingInput + "." + signature;
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to generate JWT token", ex);
        }
    }

    public Map<String, Object> parseAndValidate(String token) {
        if (token == null || token.isBlank()) {
            throw new IllegalArgumentException("Missing JWT token");
        }
        String[] parts = token.trim().split("\\.");
        if (parts.length != 3) {
            throw new IllegalArgumentException("Malformed JWT token");
        }

        String signingInput = parts[0] + "." + parts[1];
        byte[] expectedSig = sign(signingInput);
        byte[] actualSig;
        try {
            actualSig = Base64.getUrlDecoder().decode(parts[2]);
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Invalid JWT signature encoding", ex);
        }

        if (!MessageDigest.isEqual(expectedSig, actualSig)) {
            throw new IllegalArgumentException("Invalid JWT signature");
        }

        try {
            byte[] headerBytes = Base64.getUrlDecoder().decode(parts[0]);
            Map<String, Object> header = objectMapper.readValue(headerBytes, new TypeReference<>() {});
            Object algObj = header.get("alg");
            if (!"HS256".equals(algObj != null ? algObj.toString() : null)) {
                throw new IllegalArgumentException("Unsupported JWT algorithm");
            }

            byte[] payloadBytes = Base64.getUrlDecoder().decode(parts[1]);
            Map<String, Object> claims = objectMapper.readValue(payloadBytes, new TypeReference<>() {});
            Object subObj = claims.get("sub");
            if (subObj == null || subObj.toString().isBlank()) {
                throw new IllegalArgumentException("JWT token missing subject");
            }
            Object roleObj = claims.get("role");
            if (roleObj == null || roleObj.toString().isBlank()) {
                throw new IllegalArgumentException("JWT token missing role");
            }
            Object expObj = claims.get("exp");
            if (!(expObj instanceof Number expNum)) {
                throw new IllegalArgumentException("JWT token missing expiration");
            }
            long nowSeconds = System.currentTimeMillis() / 1000L;
            if (nowSeconds >= expNum.longValue()) {
                throw new IllegalArgumentException("JWT token has expired");
            }
            return claims;
        } catch (IllegalArgumentException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IllegalArgumentException("Failed to parse JWT payload", ex);
        }
    }

    private byte[] sign(String input) {
        try {
            Mac mac = Mac.getInstance(HMAC_ALG);
            mac.init(new SecretKeySpec(secretBytes, HMAC_ALG));
            return mac.doFinal(input.getBytes(StandardCharsets.UTF_8));
        } catch (Exception ex) {
            throw new IllegalStateException("HMAC signing failed", ex);
        }
    }

    private String base64UrlEncode(byte[] bytes) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
