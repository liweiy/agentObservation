CREATE TABLE knowledge_chunk (
    chunk_id VARCHAR(80) PRIMARY KEY, snapshot_id VARCHAR(40) NOT NULL,
    active BOOLEAN NOT NULL, body VARCHAR(500) NOT NULL
);
INSERT INTO knowledge_chunk VALUES
 ('P1/v1#1','kb-v1',false,'标准版退款期为14天'),
 ('P1/v2#1','kb-v2',true,'标准版退款期为7天'),
 ('P2/v1#1','kb-v2',true,'专业版退款期为30天');
CREATE TABLE agent_message (
    message_id UUID PRIMARY KEY, run_id UUID NOT NULL UNIQUE,
    trace_id VARCHAR(32), outcome VARCHAR(32) NOT NULL,
    chunk_ids VARCHAR(512) NOT NULL, created_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX agent_message_trace ON agent_message(trace_id);
