CREATE TABLE conversation (
 id UUID PRIMARY KEY, owner_hash CHAR(64) NOT NULL, revision INT NOT NULL DEFAULT 0,
 state_json TEXT NOT NULL, created_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP
);
CREATE TABLE conversation_turn (
 session_id UUID NOT NULL REFERENCES conversation(id), revision INT NOT NULL,
 message_id UUID NOT NULL UNIQUE REFERENCES agent_message(message_id),
 request_id UUID NOT NULL, command VARCHAR(40) NOT NULL, evidence TEXT NOT NULL,
 PRIMARY KEY(session_id,revision), UNIQUE(session_id,request_id)
);
CREATE TABLE feedback_event (
 event_id UUID PRIMARY KEY, message_id UUID NOT NULL REFERENCES conversation_turn(message_id),
 ordinal BIGINT GENERATED ALWAYS AS IDENTITY UNIQUE, vote INT NOT NULL CHECK(vote IN (-1,1)),
 reason VARCHAR(40) NOT NULL, note VARCHAR(300), created_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP
);
CREATE TABLE score_outbox (
 event_id UUID PRIMARY KEY REFERENCES feedback_event(event_id), trace_id VARCHAR(32),
 attempts INT NOT NULL DEFAULT 0, due_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP,
 delivered_at TIMESTAMP WITH TIME ZONE
);
