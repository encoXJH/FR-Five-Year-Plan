-- 审计日志增加操作结果与失败原因：失败操作也留痕，存量日志均为成功操作
ALTER TABLE audit_log
  ADD COLUMN result VARCHAR(16) NOT NULL DEFAULT 'SUCCESS' COMMENT '操作结果：SUCCESS / FAILED' AFTER reason,
  ADD COLUMN error_message VARCHAR(500) NULL COMMENT '失败原因（result=FAILED 时记录）' AFTER result,
  ADD CONSTRAINT chk_audit_result CHECK (result IN ('SUCCESS', 'FAILED'));