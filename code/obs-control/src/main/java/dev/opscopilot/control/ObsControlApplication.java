package dev.opscopilot.control;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/** 评分进程入口。仅 scores 模式轮询应用库，不负责创建业务表，也不参与聊天事务。 */
@SpringBootApplication
public class ObsControlApplication {
    public static void main(String[] args) {
        SpringApplication.run(ObsControlApplication.class, args);
    }
}
