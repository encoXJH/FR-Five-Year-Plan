CREATE TABLE indicator_link (
  id                  BIGINT       NOT NULL COMMENT '主键',
  source_plan_id      BIGINT       NOT NULL COMMENT '主指标所属计划，引用 plan.id',
  source_indicator_id BIGINT       NOT NULL COMMENT '主指标，引用 indicator.id；承载相同任务的下发与填报',
  linked_plan_id      BIGINT       NOT NULL COMMENT '关联指标所属计划，引用 plan.id',
  linked_indicator_id BIGINT       NOT NULL COMMENT '关联指标，引用 indicator.id；相同学院任务不再重复下发',
  source_note         VARCHAR(500) NULL COMMENT '关联来源说明',
  version             INT          NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
  created_at          DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  created_by          BIGINT       NULL COMMENT '创建人，引用 sys_user.id',
  updated_at          DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  updated_by          BIGINT       NULL COMMENT '更新人，引用 sys_user.id',
  deleted             BIGINT       NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 未删除，否则为本行 id',
  PRIMARY KEY (id),
  UNIQUE KEY uk_indicator_link_linked_active (linked_indicator_id, deleted),
  KEY idx_indicator_link_source (source_indicator_id, deleted),
  KEY idx_indicator_link_source_plan (source_plan_id, deleted),
  KEY idx_indicator_link_linked_plan (linked_plan_id, deleted),
  CONSTRAINT chk_indicator_link_not_self CHECK (source_indicator_id <> linked_indicator_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='跨计划相同任务指标关联：主指标承载任务，关联指标不重复下发';

ALTER TABLE task
  ADD COLUMN linked_source_task_id BIGINT NULL COMMENT '关联主任务，引用 task.id；非空表示相同任务已关联主计划，不重复下发与填报' AFTER top_indicator_id,
  ADD KEY idx_task_linked_source (linked_source_task_id);

INSERT INTO indicator_link
  (id, source_plan_id, source_indicator_id, linked_plan_id, linked_indicator_id, source_note, created_by, updated_by)
SELECT
  ROW_NUMBER() OVER (ORDER BY p.source_plan_id, p.source_indicator_id, p.linked_plan_id, p.linked_indicator_id),
  p.source_plan_id, p.source_indicator_id, p.linked_plan_id, p.linked_indicator_id,
  '由既有跨计划相同任务关联自动建立', 201, 201
FROM (
  SELECT DISTINCT
    CASE WHEN ta.plan_id <= tb.plan_id THEN ta.plan_id ELSE tb.plan_id END AS source_plan_id,
    CASE WHEN ta.plan_id <= tb.plan_id THEN ta.indicator_id ELSE tb.indicator_id END AS source_indicator_id,
    CASE WHEN ta.plan_id <= tb.plan_id THEN tb.plan_id ELSE ta.plan_id END AS linked_plan_id,
    CASE WHEN ta.plan_id <= tb.plan_id THEN tb.indicator_id ELSE ta.indicator_id END AS linked_indicator_id
  FROM task_completion_link l
  JOIN task ta ON ta.id = l.task_a_id
  JOIN task tb ON tb.id = l.task_b_id
  JOIN indicator ia ON ia.id = ta.indicator_id AND ia.deleted = 0
  JOIN indicator ib ON ib.id = tb.indicator_id AND ib.deleted = 0
  WHERE l.deleted = 0
    AND ta.plan_id <> tb.plan_id
) p
WHERE p.source_indicator_id <> p.linked_indicator_id;

UPDATE task_completion_link l
JOIN task ta ON ta.id = l.task_a_id
JOIN task tb ON tb.id = l.task_b_id
SET l.deleted = l.id,
    l.updated_at = CURRENT_TIMESTAMP(3)
WHERE l.deleted = 0
  AND (ta.deleted <> 0 OR tb.deleted <> 0);

SET @max_task_completion_link_id := (SELECT COALESCE(MAX(id), 0) FROM task_completion_link);

INSERT INTO task_completion_link
  (id, task_a_id, task_b_id, source_note, created_by, updated_by)
SELECT
  @max_task_completion_link_id + ROW_NUMBER() OVER (ORDER BY x.a_id, x.b_id),
  x.a_id, x.b_id, '相同指标关联自动建立', 201, 201
FROM (
  SELECT DISTINCT LEAST(ts.id, tl.id) AS a_id, GREATEST(ts.id, tl.id) AS b_id
  FROM indicator_link il
  JOIN task ts ON ts.indicator_id = il.source_indicator_id AND ts.plan_id = il.source_plan_id AND ts.deleted = 0
  JOIN task tl ON tl.indicator_id = il.linked_indicator_id AND tl.plan_id = il.linked_plan_id AND tl.deleted = 0
  WHERE il.deleted = 0 AND ts.unit_id = tl.unit_id
) x
WHERE NOT EXISTS (
  SELECT 1 FROM (
    SELECT task_a_id, task_b_id FROM task_completion_link WHERE deleted = 0
  ) existing WHERE existing.task_a_id = x.a_id AND existing.task_b_id = x.b_id
);

UPDATE task tl
JOIN indicator_link il
  ON il.linked_indicator_id = tl.indicator_id
 AND il.linked_plan_id = tl.plan_id
 AND il.deleted = 0
JOIN task ts
  ON ts.indicator_id = il.source_indicator_id
 AND ts.plan_id = il.source_plan_id
 AND ts.deleted = 0
 AND ts.unit_id = tl.unit_id
SET tl.linked_source_task_id = ts.id,
    tl.version = tl.version + 1,
    tl.updated_at = CURRENT_TIMESTAMP(3)
WHERE tl.deleted = 0
  AND tl.linked_source_task_id IS NULL;
