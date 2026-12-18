package dev.opscopilot.agent;

import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;

/** 启动时按清单核验 classpath 中的提示词。文件内容必须与登记的 SHA-256 一致，避免同一版本静默变化。 */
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
            // 按原文哈希，空格、换行与占位符变更都要求重新登记。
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
