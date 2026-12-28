package io.github.aiaugmentedemployertoolkit.service.security;

import io.github.aiaugmentedemployertoolkit.config.properties.SecurityProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.HexFormat;

/**
 * 会话凭证签发与校验。
 * <p>
 * 会话内容（对话历史）不能靠 UUID 长度当唯一防线：这里用服务端密钥对 sessionId 做 HMAC，
 * 分析响应把它通过 {@code X-Session-Token} 下发，前端读取历史时带回。
 * 攻击者即使拿到别人的 sessionId，没有密钥也伪造不出凭证。
 * <p>
 * 密钥未配置时生成进程级随机密钥：内存会话本来就随重启失效，因此默认行为是安全的；
 * 多实例部署必须配置 {@code app.security.session-secret}，否则各实例无法互认。
 */
@Component
public class SessionTokenService {

    /** 与前端约定的会话凭证请求头 */
    public static final String HEADER = "X-Session-Token";

    private static final Logger log = LoggerFactory.getLogger(SessionTokenService.class);

    private final byte[] secret;

    @Autowired
    public SessionTokenService(SecurityProperties properties) {
        this(properties.sessionSecret());
    }

    public SessionTokenService(String configuredSecret) {
        if (configuredSecret != null && !configuredSecret.isBlank()) {
            this.secret = configuredSecret.getBytes(StandardCharsets.UTF_8);
        } else {
            byte[] generated = new byte[32];
            new SecureRandom().nextBytes(generated);
            this.secret = generated;
            log.warn("未配置 app.security.session-secret，已生成进程级随机密钥；重启后旧会话凭证失效");
        }
    }

    /**
     * 为指定会话签发凭证。
     */
    public String issue(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return "";
        }
        return sign(sessionId);
    }

    /**
     * 校验会话凭证，使用常量时间比较避免时序侧信道。
     */
    public boolean verify(String sessionId, String token) {
        if (sessionId == null || sessionId.isBlank() || token == null || token.isBlank()) {
            return false;
        }
        byte[] expected = sign(sessionId).getBytes(StandardCharsets.US_ASCII);
        byte[] actual = token.getBytes(StandardCharsets.US_ASCII);
        return MessageDigest.isEqual(expected, actual);
    }

    private String sign(String sessionId) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret, "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(sessionId.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("会话凭证签名失败", e);
        }
    }
}
