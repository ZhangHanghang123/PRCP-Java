package com.prcp.business.esg.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;

/**
 * <p>ESG 桥接脚本释放器</p>
 *
 * <p>把打包在 jar 内的 {@code esg_bridge.py} 释放到服务器指定路径,
 * 供 Java 后端以 subprocess 调用。</p>
 *
 * <p><b>释放策略</b>: 目标文件不存在, 或内容与 jar 内版本不一致时覆盖。
 * 内容比对用 SHA-256, 避免每次启动都写盘 (也避免用户手改脚本被静默覆盖时无感知)。</p>
 *
 * <p>释放失败不阻断应用启动 —— ESG 桥接是可选能力,
 * 失败时仅记 WARN, 相关端点会返回明确错误。</p>
 *
 * @author zhanghh
 * @since 2026-12-11
 */
@Slf4j
@Component
public class EsgBridgeScriptDeployer implements ApplicationRunner {

    /** jar 内脚本资源路径 */
    private static final String RESOURCE = "esg_bridge.py";

    /** 目标路径 (与 application.yml 的 esg.bridge-script 一致) */
    @Value("${esg.bridge-script:/opt/citideepalm/prcp_esg_bridge.py}")
    private String targetPath;

    @Override
    public void run(ApplicationArguments args) {
        try {
            ClassPathResource res = new ClassPathResource(RESOURCE);
            if (!res.exists()) {
                log.warn("[EsgBridgeScriptDeployer] jar 内未找到 {}，ESG 桥接不可用", RESOURCE);
                return;
            }
            byte[] content;
            try (InputStream in = res.getInputStream()) {
                content = in.readAllBytes();
            }
            Path target = Paths.get(targetPath);
            Files.createDirectories(target.getParent());

            if (Files.exists(target) && sha256(Files.readAllBytes(target)).equals(sha256(content))) {
                log.info("[EsgBridgeScriptDeployer] 桥接脚本已是最新: {}", targetPath);
                return;
            }
            Files.write(target, content);
            try {
                Files.setPosixFilePermissions(target, java.nio.file.attribute.PosixFilePermissions.fromString("rwxr-xr-x"));
            } catch (Exception ignore) {
                // 非 POSIX 系统忽略
            }
            log.info("[EsgBridgeScriptDeployer] 桥接脚本已释放: {} ({} 字节)", targetPath, content.length);
        } catch (Exception e) {
            log.warn("[EsgBridgeScriptDeployer] 桥接脚本释放失败（ESG 桥接不可用）: {}", e.getMessage());
        }
    }

    /**
     * <p>计算 SHA-256 摘要</p>
     *
     * @param data 字节数组
     * @return 十六进制摘要
     */
    private static String sha256(byte[] data) {
        try {
            java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
            byte[] d = md.digest(data);
            StringBuilder sb = new StringBuilder(d.length * 2);
            for (byte b : d) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }
}
