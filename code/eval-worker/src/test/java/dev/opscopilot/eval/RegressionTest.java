package dev.opscopilot.eval;

import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class RegressionTest {
    @Test void judgeBoundary() throws Exception {
        assertThat(Regression.judge("{\"grade\":3,\"evidence\":\"s1\"}").grade()).isEqualTo(3);
        for(String invalid:new String[]{"{}","null","{\"grade\":4,\"evidence\":\"x\"}",
                "{\"grade\":0,\"evidence\":\"\"}","{\"grade\":1,\"evidence\":\"x\",\"other\":1}"})
            assertThatThrownBy(()->Regression.judge(invalid)).isInstanceOf(Exception.class);
    }
    @Test void rejectDrift() {
        assertThatThrownBy(()->Regression.oneChange(Map.of("mapping","a","model","1"),
                Map.of("mapping","b","model","2"))).isInstanceOf(IllegalArgumentException.class);
    }
}
