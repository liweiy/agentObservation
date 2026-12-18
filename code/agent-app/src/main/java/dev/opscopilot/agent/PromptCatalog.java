package dev.opscopilot.agent;

import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;

@Component
class PromptCatalog {
    record Snapshot(String version, String hash, String body) {}
    private final Map<String,Snapshot> versions = new HashMap<>();

    PromptCatalog() throws IOException {
        var manifest = new Properties();
        try (var input = new ClassPathResource("prompts/refund/manifest.properties").getInputStream()) {
            manifest.load(input);
        }
        for (String version : manifest.stringPropertyNames()) {
            String body = new ClassPathResource("prompts/refund/" + version + ".md")
                    .getContentAsString(StandardCharsets.UTF_8);
            String hash = digest(body);
            if (!hash.equals(manifest.getProperty(version)) || !body.contains("{{context}}"))
                throw new IllegalStateException("Prompt snapshot mismatch " + version);
            versions.put(version, new Snapshot(version, hash, body));
        }
    }

    Snapshot get(String version) {
        return Objects.requireNonNull(versions.get(version), "Unknown prompt version");
    }

    static String digest(String text) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
