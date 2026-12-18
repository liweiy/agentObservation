package dev.opscopilot.agent;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/** 业务入口。demo 提供合成问答和会话，live 仅开放真实模型问答。两个配置应分开启动。 */
@SpringBootApplication
public class AgentAppApplication {
    public static void main(String[] args) {
        SpringApplication.run(AgentAppApplication.class, args);
    }
}
