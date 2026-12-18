package dev.opscopilot.agent;

import org.junit.jupiter.api.Test;
import static dev.opscopilot.agent.ConversationState.Command.*;
import static org.assertj.core.api.Assertions.*;
class ConversationTest {
    @Test void replay() {
        var s=ConversationState.initial().apply(NET,1).apply(D11,2).apply(SOUTH,3).apply(IOS,4);
        assertThat(s.sources()).containsEntry("activity",2).containsEntry("platform",4);
        assertThat(s.apply(CLEAR_PLATFORM,5).platform().name()).isEqualTo("ALL");
        assertThat(s.platform().name()).isEqualTo("IOS");
        assertThatThrownBy(()->ConversationState.Command.parse("approve")).isInstanceOf(RuntimeException.class);
    }
}
