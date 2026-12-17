package com.group7.evr.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;

/**
 * Verifies Google Identity Services (GIS) ID tokens against Google's tokeninfo endpoint.
 */
@Component
@RequiredArgsConstructor
public class GoogleTokenVerifier {

    private static final String GOOGLE_TOKENINFO_URL = "https://oauth2.googleapis.com/tokeninfo?id_token=";
    private static final HttpClient HTTP_CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    private final ObjectMapper objectMapper;

    public record GoogleProfile(String email, String name, String picture, boolean emailVerified) {}

    public GoogleProfile verifyIdToken(String idToken, String expectedClientId) {
        if (!StringUtils.hasText(idToken)) {
            throw new IllegalArgumentException("Thiếu mã xác thực Google (credential).");
        }
        if (!StringUtils.hasText(expectedClientId)) {
            throw new IllegalStateException("Máy chủ chưa cấu hình GOOGLE_CLIENT_ID.");
        }

        try {
            String encodedToken = URLEncoder.encode(idToken.trim(), StandardCharsets.UTF_8);
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(GOOGLE_TOKENINFO_URL + encodedToken))
                    .timeout(Duration.ofSeconds(10))
                    .GET()
                    .build();

            HttpResponse<String> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                throw new IllegalArgumentException("Mã đăng nhập Google không hợp lệ hoặc đã hết hạn.");
            }

            JsonNode payload = objectMapper.readTree(response.body());
            String aud = payload.path("aud").asText("");
            String iss = payload.path("iss").asText("");
            String email = payload.path("email").asText("").trim().toLowerCase(Locale.ROOT);
            String name = payload.path("name").asText("").trim();
            String picture = payload.path("picture").asText("").trim();
            boolean emailVerified = "true".equalsIgnoreCase(payload.path("email_verified").asText("false"));
            long exp = payload.path("exp").asLong(0L);

            if (!expectedClientId.trim().equals(aud)) {
                throw new IllegalArgumentException("Token Google không khớp với ứng dụng EVR Fleet.");
            }
            if (!"https://accounts.google.com".equals(iss) && !"accounts.google.com".equals(iss)) {
                throw new IllegalArgumentException("Nguồn phát hành token Google không hợp lệ.");
            }
            if (exp > 0 && Instant.now().getEpochSecond() >= exp) {
                throw new IllegalArgumentException("Phiên đăng nhập Google đã hết hạn. Vui lòng thử lại.");
            }
            if (!StringUtils.hasText(email) || !emailVerified) {
                throw new IllegalArgumentException("Tài khoản Google chưa xác thực địa chỉ email.");
            }

            String resolvedName = StringUtils.hasText(name)
                    ? name
                    : email.substring(0, email.indexOf('@'));

            return new GoogleProfile(email, resolvedName, picture, true);
        } catch (IllegalArgumentException | IllegalStateException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IllegalStateException("Không thể xác thực tài khoản Google lúc này. Vui lòng thử lại.", ex);
        }
    }
}
