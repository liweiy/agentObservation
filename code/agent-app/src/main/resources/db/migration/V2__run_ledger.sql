CREATE TABLE run_stage (
  run_id UUID NOT NULL REFERENCES agent_message(run_id),
  seq INTEGER NOT NULL,
  stage VARCHAR(30) NOT NULL,
  span_id VARCHAR(16),
  fingerprint VARCHAR(64),
  elapsed_us BIGINT NOT NULL,
  input_tokens BIGINT, output_tokens BIGINT, cached_tokens BIGINT,
  cost_usd NUMERIC(24,12), price_date DATE,
  model VARCHAR(160), duplicate_call BOOLEAN NOT NULL,
  PRIMARY KEY (run_id, seq)
);
CREATE TABLE run_summary (
  run_id UUID PRIMARY KEY REFERENCES agent_message(run_id),
  metadata TEXT NOT NULL, elapsed_us BIGINT NOT NULL,
  gap_us BIGINT NOT NULL, first_output_us BIGINT,
  flags VARCHAR(240) NOT NULL
);
