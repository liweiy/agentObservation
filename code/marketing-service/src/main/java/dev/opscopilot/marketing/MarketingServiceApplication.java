package dev.opscopilot.marketing;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/** 下游服务入口。只有 sandbox 配置装配只读账本与模拟审批，独立使用自己的 Flyway 历史。 */
@SpringBootApplication
public class MarketingServiceApplication {
    public static void main(String[] args) {
        SpringApplication.run(MarketingServiceApplication.class, args);
    }
}
