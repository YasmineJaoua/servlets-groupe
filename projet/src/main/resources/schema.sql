-- Module 5 : schema (compatible MySQL et H2 en mode MySQL)

CREATE TABLE IF NOT EXISTS metrics (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  server_id VARCHAR(64) NOT NULL DEFAULT 'local',
  ts TIMESTAMP(3) NOT NULL,
  cpu_percent DOUBLE NOT NULL,
  mem_used BIGINT NOT NULL,
  mem_total BIGINT NOT NULL,
  disk_used BIGINT NOT NULL,
  disk_total BIGINT NOT NULL
);

CREATE INDEX idx_metrics_ts ON metrics (server_id, ts);

CREATE TABLE IF NOT EXISTS tasks (
  id VARCHAR(36) PRIMARY KEY,
  name VARCHAR(120) NOT NULL,
  status VARCHAR(16) NOT NULL,
  progress INT NOT NULL DEFAULT 0,
  started_at TIMESTAMP(3) NULL,
  ended_at TIMESTAMP(3) NULL,
  error_message TEXT NULL
);

CREATE TABLE IF NOT EXISTS notifications (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  level VARCHAR(16) NOT NULL,
  source VARCHAR(64),
  message TEXT NOT NULL,
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
);

CREATE INDEX idx_notif_created ON notifications (created_at);
