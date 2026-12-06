package com.example.framepost.auth;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Map;

import jakarta.servlet.http.HttpSession;

import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

import com.example.framepost.config.GoogleOAuthProperties;

@Service
public class GoogleOAuthService {

    private static final String STATE_ATTRIBUTE = "framepost_google_oauth_state";
    private static final String RETURN_TO_ATTRIBUTE = "framepost_google_oauth_return_to";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final RestTemplate restTemplate = new RestTemplate();
    private final GoogleOAuthProperties properties;

    public GoogleOAuthService(GoogleOAuthProperties properties) {
        this.properties = properties;
    }

    public String createState(HttpSession session, String returnTo) {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String state = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        session.setAttribute(STATE_ATTRIBUTE, state);
        session.setAttribute(RETURN_TO_ATTRIBUTE, returnTo);
        return state;
    }

    public String authorizationUrl(String state) {
        return "https://accounts.google.com/o/oauth2/v2/auth"
                + "?client_id=" + encode(properties.clientId())
                + "&redirect_uri=" + encode(properties.redirectUri())
                + "&response_type=code"
                + "&scope=" + encode("openid email profile")
                + "&state=" + encode(state)
                + "&access_type=online";
    }

    public String consumeState(HttpSession session, String state) {
        if (session == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid OAuth state");
        }
        Object expected = session.getAttribute(STATE_ATTRIBUTE);
        Object savedReturnTo = session.getAttribute(RETURN_TO_ATTRIBUTE);
        session.removeAttribute(STATE_ATTRIBUTE);
        session.removeAttribute(RETURN_TO_ATTRIBUTE);
        if (!(expected instanceof String) || !expected.equals(state)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid OAuth state");
        }
        String returnTo = savedReturnTo instanceof String ? (String) savedReturnTo : "/home";
        return returnTo.startsWith("/") && !returnTo.startsWith("//") ? returnTo : "/home";
    }

    public GoogleProfile fetchProfile(String code) {
        try {
            MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
            form.add("code", code);
            form.add("client_id", properties.clientId());
            form.add("client_secret", properties.clientSecret());
            form.add("redirect_uri", properties.redirectUri());
            form.add("grant_type", "authorization_code");

            HttpHeaders tokenHeaders = new HttpHeaders();
            tokenHeaders.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
            Map<?, ?> token = restTemplate.postForObject(
                    URI.create("https://oauth2.googleapis.com/token"),
                    new HttpEntity<>(form, tokenHeaders),
                    Map.class
            );
            String accessToken = value(token, "access_token");
            if (accessToken == null || accessToken.isBlank()) {
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Google token exchange failed");
            }

            HttpHeaders profileHeaders = new HttpHeaders();
            profileHeaders.setBearerAuth(accessToken);
            ResponseEntity<Map> profileResponse = restTemplate.exchange(
                    URI.create("https://www.googleapis.com/oauth2/v3/userinfo"),
                    HttpMethod.GET,
                    new HttpEntity<>(profileHeaders),
                    Map.class
            );
            Map<?, ?> profile = profileResponse.getBody();
            String subject = value(profile, "sub");
            String email = value(profile, "email");
            String name = value(profile, "name");
            boolean verified = Boolean.parseBoolean(value(profile, "email_verified"));
            if (subject == null || email == null || name == null || !verified) {
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Google profile is incomplete");
            }
            return new GoogleProfile(subject, email, name);
        } catch (RestClientException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Google authentication request failed", exception);
        }
    }

    private String value(Map<?, ?> values, String key) {
        Object value = values == null ? null : values.get(key);
        return value == null ? null : String.valueOf(value);
    }

    private String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
