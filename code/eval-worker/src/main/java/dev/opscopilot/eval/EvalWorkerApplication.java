package dev.opscopilot.eval;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/** 首个参数为 regression 时直接运行批处理并返回门禁退出码，其他情况启动管理端点。 */
@SpringBootApplication
public class EvalWorkerApplication {
    public static void main(String[] args) {
        if (args.length>0 && args[0].equals("regression")) {
            try {
                System.exit(Regression.run(java.nio.file.Path.of(args[1]),java.nio.file.Path.of(args[2]),
                        Integer.parseInt(args[3]),args[4]));
            } catch (Exception failure) {
                System.err.println("eval_failed: "+failure.getClass().getSimpleName());
                System.exit(20);
            }
            return;
        }
        SpringApplication.run(EvalWorkerApplication.class, args);
    }
}
