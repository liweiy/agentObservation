CREATE TABLE grant_plan (
 change_id UUID PRIMARY KEY, plan_hash VARCHAR(64) NOT NULL, quantity INT NOT NULL,
 expiry TIMESTAMP WITH TIME ZONE NOT NULL, state VARCHAR(20) NOT NULL
);
CREATE TABLE grant_entry (
 change_id UUID NOT NULL REFERENCES grant_plan(change_id), recipient INT NOT NULL,
 PRIMARY KEY(change_id,recipient)
);
CREATE TABLE change_audit (
 change_id UUID NOT NULL, step VARCHAR(20) NOT NULL, trace_id VARCHAR(32),
 recorded_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP, PRIMARY KEY(change_id,step)
);
