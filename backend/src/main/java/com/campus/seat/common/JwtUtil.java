package com.campus.seat.common;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;

@Component
public class JwtUtil {
    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Value("${app.jwt.secret}")
    private String secret;

    @Value("${app.jwt.expire-hours:48}")
    private long expireHours;

    public String createToken(Long userId, String studentNo, String role, String realName) {
        try {
            Map<String, Object> header = new HashMap<String, Object>();
            header.put("alg", "HS256");
            header.put("typ", "JWT");

            long nowSec = System.currentTimeMillis() / 1000L;
            Map<String, Object> payload = new HashMap<String, Object>();
            payload.put("uid", userId);
            payload.put("sno", studentNo);
            payload.put("role", role);
            payload.put("name", realName);
            payload.put("iat", nowSec);
            payload.put("exp", nowSec + expireHours * 3600L);

            String h = base64Url(MAPPER.writeValueAsBytes(header));
            String p = base64Url(MAPPER.writeValueAsBytes(payload));
            String sig = hmacSha256(h + "." + p, secret);
            return h + "." + p + "." + sig;
        } catch (Exception e) {
            throw new IllegalStateException("JWT sign error", e);
        }
    }

    public Map<String, Object> parseToken(String token) {
        try {
            if (token == null || token.trim().isEmpty()) {
                return null;
            }
            String[] parts = token.split("\\.");
            if (parts.length != 3) {
                return null;
            }
            String expectedSig = hmacSha256(parts[0] + "." + parts[1], secret);
            if (!expectedSig.equals(parts[2])) {
                return null;
            }
            byte[] payloadBytes = Base64.getUrlDecoder().decode(parts[1]);
            Map<String, Object> claims = MAPPER.readValue(payloadBytes, new TypeReference<Map<String, Object>>() {});
            Number exp = (Number) claims.get("exp");
            if (exp == null || exp.longValue() < (System.currentTimeMillis() / 1000L)) {
                return null;
            }
            return claims;
        } catch (Exception e) {
            return null;
        }
    }

    private String hmacSha256(String data, String key) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return base64Url(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
    }

    private String base64Url(byte[] bytes) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
