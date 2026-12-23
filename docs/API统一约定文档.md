# 福州软件职业技术学院 · 五年计划指标管理平台 API 统一约定文档

| 项目 | 内容 |
| --- | --- |
| 文档版本 | V0.2（草案） |
| 编写日期 | 2026-10-26 |
| 依据文档 | [五年计划指标管理平台-需求文档.md](./五年计划指标管理平台-需求文档.md)（V0.5） |
| 适用对象 | 后端服务、PC Web 前端、飞书 H5（PC / 移动端）、可视化大屏、第三方集成（飞书、中台） |

> 本文档规定所有接口**共同遵守**的规则：地址、命名、数据类型、认证、请求和响应格式、错误码、文件、枚举、日志、安全、版本等。第 15 章是按需求模块整理的接口资源清单草案，字段细节以开发阶段生成的 OpenAPI 文档为准。
>
> 用词说明：**必须** = 强制；**应** = 强烈建议，不遵守要有理由；**可** = 可选。
>
> **2026-10-29 现行分解契约**：`GET/PUT /indicators/{indicatorId}/allocation` 的 `indicatorId` 新流程传可量化 A，B 直接关联 A；`POST /plans/{planId}/distribute` 可直接下发 A 的学院任务。新 B 编号为 `{A编号}-{单元编码}`，`task.indicatorId=task.topIndicatorId=A.id`，`task_year.indicatorId` 同步为 A。纯 A→B 仅执行 `40002` 与 `50001` 守恒，`40003` 仅用于历史 A/A+。创建、decomposition、导入和模板不再新增 A_PLUS，违规返回 `40006`；旧 A+ 读接口、旧编号和既有执行记录保持兼容。统计树统一返回 A→B。

---

## 1. 总则

1. **资源导向（RESTful）**：URL 表示资源，HTTP 方法表示操作；状态流转等非增删改查的业务动作，统一用“动作子路径”表示（见 2.5）。
2. **统一响应**：所有 JSON 接口必须返回统一结构（见第 6 章），文件流接口除外。
3. **语义化状态码**：HTTP 状态码表示错误大类，`code` 表示具体业务错误。
4. **服务端兜底**：权限、数据范围、守恒校验、状态流转校验必须由服务端完成，前端校验只用来改善体验。
5. **可追溯**：每个请求都有 `requestId`，所有写操作自动写入审计日志。
6. **向后兼容**：同一主版本内只能做兼容性变更（见第 12 章）。

---

## 2. 基础约定

### 2.1 协议与地址

- 必须使用 **HTTPS**。
- 统一前缀：`/api/v1`。

| 环境 | 基础地址（示例，部署时确定） |
| --- | --- |
| 开发 | `https://dev-metrics.example.edu.cn/api/v1` |
| 测试 | `https://test-metrics.example.edu.cn/api/v1` |
| 生产 | `https://metrics.example.edu.cn/api/v1` |

### 2.2 编码与内容类型

| 场景 | Content-Type |
| --- | --- |
| 普通请求和响应 | `application/json; charset=utf-8` |
| 文件上传 | `multipart/form-data` |
| 分片上传的分片内容 | `application/octet-stream` |
| 文件下载 | 通过签名地址获取（见第 8 章），不经过业务接口直接返回文件流 |

- 字符编码统一为 **UTF-8**。
- 除文件上传外，请求体不得超过 **1 MB**。

### 2.3 命名规范

| 对象 | 规则 | 示例 |
| --- | --- | --- |
| URL 路径 | 全小写，单词之间用 `-`；资源用**复数名词** | `/plans`、`/audit-logs`、`/major-groups` |
| 路径参数 | 小驼峰，带 `Id` 后缀 | `/plans/{planId}/indicators` |
| 查询参数 | 小驼峰 | `?unitId=xx&pageSize=20` |
| JSON 字段 | 小驼峰 | `totalTarget`、`yearTargets` |
| 枚举值 | 全大写，单词之间用下划线 | `A_PLUS`、`PENDING_REVIEW` |
| 布尔字段 | 以 `is` / `has` 开头 | `isQuantifiable`、`isHistorical`、`hasAttachment` |
| 时间字段 | 以 `At` 结尾（日期时间），以 `Date` 结尾（只有日期） | `createdAt`、`dueDate` |
| 主键 / 外键 | `id` / `xxxId` | `planId`、`ownerId` |
| 比率字段 | 以 `Rate` 结尾 | `completionRate`、`growthRate` |
| 数量字段 | 以 `Count` 结尾 | `taskCount` |

业务术语的英文命名必须统一：

| 中文 | 英文 | 中文 | 英文 |
| --- | --- | --- | --- |
| 计划 | plan | B 任务 | task |
| 模板 | template | 填报 | submission |
| 主体 | subject | 审核 | review |
| S 级任务（后台目录） | direction | 指标调整（延期 / 转移） | adjustment |
| 指标（A / A+） | indicator | 里程碑 | milestone |
| 指标层级 | level | 执行单元 | orgUnit / unit |
| 分解矩阵 | allocation | 专业群 | majorGroup |
| 下发 | distribute | 年度核算 | settle |
| 建设方向负责人 / 学院项目负责人 | owner | 审计日志 | auditLog |

### 2.4 HTTP 方法语义

| 方法 | 用途 | 幂等 |
| --- | --- | :-: |
| `GET` | 查询，不得修改数据 | ✅ |
| `POST` | 新建资源，或执行业务动作 | ❌（要求幂等时配合 `Idempotency-Key`，见 5.6） |
| `PUT` | 整体替换（如年度目标、分解矩阵） | ✅ |
| `PATCH` | 部分更新：只修改请求中传了的字段 | ✅ |
| `DELETE` | 删除；业务数据一律**逻辑删除** | ✅ |

### 2.5 URL 设计

- 资源嵌套**最多两层**：`/plans/{planId}/indicators` ✅；`/plans/{planId}/indicators/{indicatorId}/tasks/{taskId}` ❌（应改为 `/tasks/{taskId}`）。
- 已知 ID 的单个资源，直接用顶层路径访问：`/indicators/{indicatorId}`、`/tasks/{taskId}`。
- **业务动作**统一写成 `POST /{资源}/{id}/{动词}`，动词用小写加 `-` 连接：

| 动作 | 路径 |
| --- | --- |
| 下发 | `POST /plans/{planId}/distribute` |
| 确认接收 | `POST /tasks/{taskId}/accept` |
| 提交填报 | `POST /submissions/{submissionId}/submit` |
| 审核 | `POST /submissions/{submissionId}/review` |
| 调整审批 | `POST /adjustments/{adjustmentId}/decision` |
| 年度核算 | `POST /plans/{planId}/years/{year}/settle` |

### 2.6 请求头与响应头

**请求头**

| 名称 | 必填 | 说明 |
| --- | :-: | --- |
| `Authorization` | 除公开接口外必填 | `Bearer {accessToken}` |
| `Content-Type` | 有请求体时必填 | 见 2.2 |
| `X-Request-Id` | 否 | 客户端生成的 UUID；不传则由服务端生成 |
| `Idempotency-Key` | 部分接口必填 | UUID，见 5.6 |
| `X-Client-Type` | 是 | `WEB` / `FEISHU_PC` / `FEISHU_MOBILE` / `SCREEN` |
| `X-Client-Version` | 否 | 前端版本号，便于排查问题 |

**响应头**

| 名称 | 说明 |
| --- | --- |
| `X-Request-Id` | 与响应体中的 `requestId` 相同 |
| `Retry-After` | 返回 429 时，提示多少秒后可以重试 |
| `Deprecation` / `Sunset` | 接口即将下线时返回（见第 12 章） |

---

## 3. 数据类型约定

### 3.1 基本类型

| 类型 | JSON 类型 | 规则 | 示例 |
| --- | --- | --- | --- |
| ID | string | 64 位雪花 ID **必须用字符串传输**，避免 JS 丢失精度 | `"1849000000000000101"` |
| 业务编号 | string | 新 A：`{方向编码}{两位序号}`，如 `A01`、`B01`；新 B：`{A编号}-{数字单元编码}`；V21 将存量新 A→B 任务按当前指标与单元编码统一重编，历史 A+ 下的旧 B 编号原样保留 | `"B01-03"` |
| 年度 | integer | 自然年（需求文档 Q8） | `2026` |
| 日期 | string | `YYYY-MM-DD` | `"2026-12-31"` |
| 日期时间 | string | ISO 8601，带时区。服务端统一返回 `+08:00`，接收任意时区 | `"2026-10-22T16:08:43+08:00"` |
| 指标数值 | number | 最多 4 位小数；服务端用 Decimal 存储和计算，前端**不得**自行汇总 | `12.5` |
| 比率 / 百分比 | number | **一律用小数传输**（0.15 表示 15%），最多 6 位小数，前端负责 ×100 显示 | `0.15` |
| 布尔 | boolean | 只能是 `true` / `false` | `true` |
| 枚举 | string | 见第 9 章；前端遇到未知枚举值时显示原值，不得报错 | `"A_PLUS"` |
| 文件大小 | integer | 单位：字节 | `52428800` |

### 3.2 空值规则

- 响应中的字段**必须始终存在**，没有值时返回 `null`，不得省略字段。
- 数组没有元素时返回 `[]`，不得返回 `null`。
- 字符串“没有值”用 `null` 表示，不用空串 `""`。
- `PATCH` 请求：**不传**某字段表示不修改；传 `null` 表示清空（仅限可空字段）。

### 3.3 通用字段

所有可修改的业务资源都必须带有以下字段：

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| `id` | string | 主键 |
| `version` | integer | 乐观锁版本号，见 5.7 |
| `createdAt` / `updatedAt` | string | 创建 / 更新时间 |
| `createdBy` / `updatedBy` | UserRef | 创建人 / 更新人 |

### 3.4 引用对象

接口返回关联对象时，统一用精简的引用结构，不展开完整对象：

```json
{
  "owner": { "id": "1849000000000000201", "name": "张三" },
  "unit": { "id": "1849000000000000301", "code": "C03", "name": "数字影视传媒产业学院" },
  "indicator": { "id": "1849000000000000101", "code": "A01-2", "name": "新增省级教学成果奖", "level": "A_PLUS" }
}
```

### 3.5 指标值对象 `MetricValue`

填报值、认定值、完成值统一使用 `MetricValue`，**由统计口径 `statCaliber` 决定使用哪个字段**，其他字段为 `null`：

| statCaliber | 采集字段 | 含义 | 服务端计算的只读字段 |
| --- | --- | --- | --- |
| `INCREMENT` 增量累计型 | `amount` | 本次新增数量 | — |
| `STOCK` 存量时点型 | `total` | 当前总量 | `increment`（与上年相比的增量） |
| `GROWTH` 增长率型 | `total` | 本年总量（不直接填增长率） | `growthRate` |
| `RATIO` 占比型 | `numerator`、`denominator` | 分子、分母 | `rate` |
| `DIRECT_PERCENT` 直填百分比型 | `percent` | 直接填写的百分比（小数） | — |
| `BOOLEAN` 是否型 | `achieved` | 是否完成 | — |

```json
{ "amount": null, "total": null, "numerator": 62, "denominator": 100, "percent": null, "achieved": null, "rate": 0.62, "growthRate": null, "increment": null }
```

### 3.6 年度目标对象 `YearTarget`

```json
{ "year": 2026, "target": 1 }
```

`target` 的含义同样由 `statCaliber` 决定：

| statCaliber | `target` 含义 | 类型 |
| --- | --- | --- |
| `INCREMENT` | 当年的增量目标 | number |
| `STOCK` / `GROWTH` | 当年年末应达到的总量 | number |
| `RATIO` / `DIRECT_PERCENT` | 当年应达到的比率（小数） | number |
| `BOOLEAN` | 计划完成的那一年为 `true`，其他年份为 `null` | boolean / null |

### 3.7 S / A / A+ / B 核心资源字段

| 资源 / DTO | 字段 | 类型 | 契约规则 |
| --- | --- | --- | --- |
| `DirectionDtos` | `code` | string | 建设方向计划内字母编号，只读；按计划内 `sort` 顺序自动生成，1–26 为 `A`–`Z`、27–52 为 `AA`–`ZZ`，之后每轮重复次数加一。创建后不复用、不随删除或排序重排；展示统一为 `编号 · 名称` |
| `DirectionDtos` | `leaderId` | string / null | S 总负责人 ID；新增、修改时传该字段，配置对象必须是启用且具有 `LEADER` 角色的用户。仅建立责任关联，不新增角色、数据范围或审批节点 |
| `DirectionDtos` | `leader` | UserRef / null | S 列表和详情返回的总负责人精简引用，只读；未配置时为 `null`，与 `leaderId` 同时返回 |
| `Indicator` | `isQuantifiable` | boolean | 仅 A 使用；`false` 时只保留 S 归属、名称、性质、说明和负责人，量化字段均为 `null`，不生成 A+ / B，不进入填报、审核、核算和完成率统计 |
| `Indicator` | `directionId` | string / null | A 可空且不作为下发门槛；只能由 ADMIN 在系统管理中修改，自身或下属已下发后锁定；普通指标表单、列表和详情不展示该字段或 S 信息 |
| `OrgUnit` | `isBAssignable` | boolean | 与既有 `isEnabled` 共同决定能否承接新 B；分解预览、保存、下发和转移接收统一校验二者均为 `true`，不得按单元编码硬编码 |
| `Task` | `isHistorical` | boolean | 列表和详情必须返回。`true` 时目标冻结、全部执行写操作禁止，详情和审计仍按数据范围可读 |
| `Task` | `staff` / `assignableStaff` / `canAssignStaff` | array / array / boolean | 详情返回当前干事、同学院负责人可选择的本学院全部启用纯 STAFF 及是否可编辑；无干事或无候选人返回 `[]`，不通过全校用户选项组装候选人 |
| `IndicatorDtos` | `bSummaries` | array | 指标详情的下属 B 概要数组，空时返回 `[]`；数组项使用 `level=B` 和 `isHistorical` |
| 统计树节点 | `level` / `isHistorical` | string / boolean | B 叶节点固定返回 `level=B`，并返回 `isHistorical`；所有节点均不返回 `directionId`，统计树固定为 A → A+ → B，不包含 S 层 |

B 的层级枚举、DTO 字段和统计叶节点只使用上述命名，不提供兼容别名。普通业务接口、统计、大屏及模板结构预览不得返回 S 名称、方向筛选或方向下钻数据；系统管理的 S 接口和模板后台复制逻辑除外。

---

## 4. 认证与鉴权

### 4.1 登录方式

| 场景 | 方式 | 接口 |
| --- | --- | --- |
| 飞书内打开（PC / 移动端） | 客户端内自动发起飞书 OAuth，授权后由后端 `/api/callback` 接收并跳转免登页，再用一次性 `code` 换取 Token | `GET /auth/feishu/authorize-url` → `GET /api/callback` → `POST /auth/feishu/login` |
| 普通浏览器 | 跳转到飞书 OAuth 授权页，授权后由后端完整路径 `/api/callback` 接收并跳转免登页，再用 `code` 换取 Token | `GET /auth/feishu/authorize-url` → `GET /api/callback` → `POST /auth/feishu/login` |
| 备用 | 账号密码 + 图形验证码 | `POST /auth/login` |

```mermaid
sequenceDiagram
    participant H as 飞书 H5 前端
    participant F as 飞书客户端/开放平台
    participant S as 平台后端
    H->>F: 发起 OAuth（随机 state）
    F-->>H: /api/callback?code=一次性授权码&state=原值
    H->>H: 校验 state，一次性消费 returnTo 上下文并清除 code/state
    H->>S: POST /auth/feishu/login { code }
    S->>F: 用 code 换取飞书用户身份
    F-->>S: open_id / user_id
    S->>S: 匹配平台用户，校验账号状态
    S-->>H: accessToken + refreshToken + 用户信息
    H->>H: 恢复合法站内业务 fullPath；无目标时进入角色首页
```

机器人卡片“查看详情”不增加专用认证接口：卡片仍指向原业务地址，未登录或会话失效时按上述 OAuth 流程完成登录并恢复完整 path/query。前端以 sessionStorage 保存 10 分钟有效、一次性消费的 `{state, returnTo, createdAt}`，returnTo 仅允许已知站内路由，首次绑定成功后使用同一目标。Token、refreshToken 和 bindingTicket 不得进入 URL。任务 `year`、审核 `reviewNode/planId/submissionId`、调整 `scope/adjustmentId` 属于页面定位参数，不构成授权依据；非当前自然年任务只读，其他数据访问仍执行第 4.3 节校验。H5 业务页顶部返回按钮不使用浏览器历史进入 Login / FeishuCallback 或外部授权页，应按既有路由父级规则安全返回，避免重复触发 OAuth。

### 4.2 Token

| Token | 有效期 | 说明 |
| --- | --- | --- |
| `accessToken` | 2 小时 | JWT，放在 `Authorization: Bearer ...` 中 |
| `refreshToken` | 7 天 | 只用于 `POST /auth/refresh`。**每次刷新都会签发新的 refreshToken，旧的立即失效** |

- Token **不得**出现在 URL 中；前端应保存在内存或 `sessionStorage` 中。
- 退出登录（`POST /auth/logout`）后，服务端必须让 refreshToken 失效。
- 账号被停用或角色变更后，用户在下一次刷新 Token 时生效；涉及高风险的变更，可以由服务端强制让 Token 失效。

### 4.3 鉴权模型

- **功能权限**：用户可能同时有多个角色（`ADMIN`、`LEADER`、`SCHOOL_OWNER`、`UNIT_OWNER`、`STAFF`），服务端按所有角色的**并集**计算权限，前端不需要传当前角色。
- **数据权限**：
  - 平台管理员、校级负责人：全校数据；
  - 建设方向负责人：自己负责的 A / A+ 及其下属的 B，以及这些指标所属的计划；
  - 学院项目负责人：本单元的 B 任务、这些任务关联的 A / A+ 及父 A，以及所属计划；无关兄弟指标和其他学院任务不可见；
  - 干事：`ASSIGNED` 范围，仅实时 `task_staff` 分配给本人的 B 任务及其必要关联数据；不能因所属单元看到全院任务，移除分配后立即失效。职业培训另按 `training_sheet_staff` 的实时采集表分配关系访问，不复用 task_staff。
- 多角色的数据范围同样取并集。计划详情和指标树必须在服务端校验可见范围，不能只依赖前端过滤，也不能从可见 A 带出其他不可见兄弟 B。
- S 总负责人只是 `direction.leaderId` 的责任关联，不新增角色或数据范围，不改变 LEADER 全校可见规则及既有调整审批链；S 配置使用 ADMIN / LEADER 的 `system:manage`，并由服务层复核角色。
- 前端通过 `GET /auth/me` 获取 `roles`、`permissions`（权限码）和 `dataScope`，用来控制菜单和按钮的显示；**服务端必须对每个请求重新校验**。
- 角色功能权限由 ADMIN 在 `GET /PUT /role-permissions` 中按四类固定角色配置。权限目录使用服务端白名单：`configurableRoles` 允许开关，`lockedRoles` 必须保留，其他角色组合禁止授予；ADMIN 的全部权限锁定。`user:create` 允许 ADMIN 取消 LEADER / SCHOOL_OWNER / UNIT_OWNER 的授权，取消后菜单、路由、`POST /users` 及 `/users/staff` 管理接口均失效。多角色仍取配置后的权限并集，服务端每次认证时重新读取，相关用户刷新页面或重新登录后更新前端展示。
- LEADER 自 V43 起默认获得 `system:manage`，该权限为其核心锁定权限；V43 仅对既有数据库幂等补授权，不改变角色编码、数据范围或其他权限。PC 对 LEADER 只显示五个指定系统管理页签，具体清单见 15.10；该展示约束不替代服务端鉴权，主要建设方向、总负责人及 A 归属由 ADMIN / LEADER 配置。
- STAFF 不作为第五类独立配置角色，动态继承 UNIT_OWNER 当前生效权限并排除 `user:create`、`submission:review`，再与本人其他角色权限取并集；STAFF + UNIT_OWNER 时保留 UNIT_OWNER 自身的上述权限。`training:fill` 可由纯 STAFF 继承并限本人已分配培训采集表，未分配时 `/auth/me` 不返回该权限且服务端逐表拒绝，仍不获得审核权限。任务分配不新增权限码，同学院任一 UNIT_OWNER 均可操作，候选人覆盖本学院全部启用纯 STAFF，不受任务负责人和干事创建人限制。
- UNIT_OWNER 的 `/users/staff` 写接口管理归属本学院任意负责人的纯 STAFF（当前 UNIT_OWNER 的 unitIds 与目标 user_unit 有交集，不限创建人）及 `createdBy=当前负责人`、同学院的 UNIT_OWNER；他人创建的 UNIT_OWNER、多角色、外院和无学院关系账号均返回 20005。GET /users 的全校目录查看范围不因该写权限扩大，响应以 createdBy / manageable 标识可管理行。角色互转必须带 version + reason，有效业务引用和当前任务/培训分配阻断；非 ADMIN 负责人不能将干事提升为学院负责人（20004），将负责人转为干事时其未归档培训采集表自动移交同单元的操作负责人，操作人不在该单元时仍阻断；转 STAFF 写 owner_user_id=当前负责人，转 UNIT_OWNER 清空，createdBy 和历史业务记录不变。
- `DELETE /users/{userId}` 仅限 ADMIN 的 `system:manage`，必须携带 `version + reason`。逻辑删除后清理当前 `user_role`、`user_unit`、`task_staff`、`training_sheet_staff` 并吊销 refreshToken，历史业务外键及姓名展示保留；当前有效负责人引用、未删除下属干事、草稿/待审填报和在途调整必须阻断，禁止删除本人及最后一名启用 ADMIN。
- 角色权限配置只改变功能权限，不改变角色编码、数据范围、资源归属、固定调整审批链以及目标调整、材料绑定等专属业务规则。`submission:review` 授予 LEADER 和 UNIT_OWNER，UNIT_OWNER 初审归属干事填报、LEADER 终审全校填报；SCHOOL_OWNER 不参与新审核链，STAFF 不继承审核权限。
- 访问超出数据范围的资源时，返回 `403` + `20005`。

**权限码命名**：`{资源}:{动作}`，例如：

| 权限码 | 含义 |
| --- | --- |
| `plan:manage` | 新建、修改、归档计划，管理模板 |
| `indicator:edit` | 编辑 A / A+ 指标 |
| `indicator:budget` | 维护 A 级指标总预算；ADMIN / LEADER 全校，SCHOOL_OWNER 限本人负责的 A；与 `indicator:edit` 独立，不受已下发指标编辑保护限制 |
| `allocation:edit` | 编辑分解矩阵 |
| `task:distribute` | 下发 B 任务 |
| `task:accept` | 确认接收 B 任务 |
| `submission:submit` | 填报和提交 |
| `submission:review` | 审核 |
| `adjustment:apply` | 发起延期 / 转移 |
| `adjustment:decide` | 初审、确认接收、审批 |
| `settlement:manage` | 年度核算、解锁、五年核算 |
| `screen:view` / `stats:view` | 查看大屏 / 统计报表 |
| `audit-log:view` / `audit-log:export` | 查看 / 导出日志 |
| `system:manage` | 系统管理；LEADER 自 V43 起默认授予并作为核心权限锁定，PC 仅展示指定的五个页签，其他系统管理页签仅 ADMIN 显示 |
| `user:create` | 按创建人角色矩阵分级创建用户；UNIT_OWNER 还可通过 /users/staff 管理归属本学院任意负责人的纯 STAFF 及本人创建且同学院的 UNIT_OWNER，其他角色的通用用户管理仍使用 `system:manage` |
| `material:view` / `material:upload` | 查看材料 / 上传业务材料（直接绑定材料库仍受业务角色限制） |

---

## 5. 请求约定

### 5.1 分页

| 参数 | 类型 | 默认值 | 说明 |
| --- | --- | --- | --- |
| `page` | integer | 1 | 页码，从 1 开始 |
| `pageSize` | integer | 20 | 每页条数，最大 100 |

不分页的列表接口（如字典、执行单元）必须在接口文档中说明，且最多返回 1000 条。

### 5.2 排序

`sort=字段:方向`，多个字段之间用英文逗号分隔；方向为 `asc` 或 `desc`。只允许按接口文档列出的字段排序。

```
GET /api/v1/tasks?sort=dueDate:asc,code:asc
```

### 5.3 过滤

| 规则 | 示例 |
| --- | --- |
| 等值过滤：参数名与字段名相同 | `?unitId=xx&year=2026` |
| 多值过滤：值之间用英文逗号分隔 | `?status=PENDING_REVIEW,REJECTED` |
| 范围过滤：`xxxFrom` / `xxxTo`，两端都包含 | `?createdAtFrom=2026-01-01T00:00:00+08:00&createdAtTo=2026-12-31T23:59:59+08:00` |
| 关键字模糊搜索 | `?keyword=教学成果` |

### 5.4 参数校验

- 服务端必须校验所有参数（必填、类型、长度、取值范围、枚举、业务规则）。
- 名称类字段 ≤ 200 字，说明类字段 ≤ 2000 字，只允许纯文本，**不接受 HTML**。
- 请求中的未知字段会被忽略；已知字段的类型不对时，返回 `400` + `10001`。

### 5.5 只读字段

`id`、`version` 以外的系统字段（`createdAt`、`code`、`status`、各种计算值等），即使客户端传了也会被忽略。**状态只能通过业务动作接口改变**，不能用 `PATCH` 直接修改。

### 5.6 幂等

下列接口**必须**带 `Idempotency-Key`（UUID）：

- 下发、确认接收、提交填报、审核；
- 发起调整、调整审批（`decision`）；
- 指标及用户导入确认、年度核算、五年核算、解锁；
- 一页式分解（新建 A+ 并保存 B 草稿）；
- 指标预算维护（`PUT /indicators/{indicatorId}/budget`）；
- 创建导出任务。

规则：

- 服务端保存 Key **24 小时**；
- 同一个 Key、相同的请求体再次提交时，直接返回第一次的结果；
- 同一个 Key、不同的请求体，返回 `409` + `10004`。

### 5.7 并发控制（乐观锁）

- 可修改的资源都有 `version` 字段。`PUT` / `PATCH` 以及会改变资源状态的业务动作，请求中**必须**带上当前的 `version`。
- 版本号不一致时，返回 `409` + `10005`，`errors[0].message` 中会带上最新的版本号；前端应提示用户“数据已被他人修改，请刷新后重试”。
- 典型场景：多人同时编辑分解矩阵、审核和撤回同时发生、并发审批。

### 5.8 批量操作

- 路径：`POST /{资源}/batch-{动作}`，例如 `POST /submissions/batch-review`。
- 每次最多 200 条。
- 默认**逐条处理**（某一条失败不影响其他条），响应格式如下：

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "successCount": 18,
    "failCount": 2,
    "failures": [
      { "index": 3, "id": "1849000000000000501", "code": 60001, "message": "当前状态不允许审核" }
    ]
  },
  "requestId": "6f1c0c2e-1d7a-4b8e-9d0f-2b7a1c3e4f50"
}
```

---

## 6. 响应约定

### 6.1 统一响应结构

```json
{
  "code": 0,
  "message": "success",
  "data": {},
  "requestId": "6f1c0c2e-1d7a-4b8e-9d0f-2b7a1c3e4f50"
}
```

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| `code` | integer | 业务码，`0` 表示成功，其他值见第 7 章 |
| `message` | string | 中文提示，可以直接展示给用户 |
| `data` | object / array / null | 业务数据；没有返回内容时为 `null` |
| `requestId` | string | 请求追踪 ID |
| `errors` | array | 只在出错时出现：`[{ "field": "字段路径", "message": "说明" }]` |

### 6.2 分页响应

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "items": [],
    "total": 128,
    "page": 1,
    "pageSize": 20
  },
  "requestId": "..."
}
```

### 6.3 错误响应

```json
{
  "code": 50001,
  "message": "B 分解合计低于指标目标，不能下发",
  "data": null,
  "requestId": "...",
  "errors": [
    { "field": "indicators[0].yearTargets[2026]", "message": "A01-2 在 2026 年：各学院合计 0，低于指标目标 1" }
  ]
}
```

### 6.4 HTTP 状态码

| HTTP 状态码 | 使用场景 | 业务码范围 |
| --- | --- | --- |
| 200 | 成功（包括新建和业务动作） | 0 |
| 400 | 参数格式或校验错误 | 10001、10002 |
| 401 | 未登录、Token 无效或过期 | 20001–20003 |
| 403 | 没有功能权限或数据权限 | 20004、20005 |
| 404 | 资源不存在或已删除 | 10003 |
| 409 | 状态冲突、版本冲突、幂等冲突 | 10004、10005，以及各模块的状态类错误 |
| 413 | 文件或请求体过大 | 80002 |
| 422 | 违反业务规则（守恒、截止期等） | 各模块的规则类错误 |
| 429 | 请求过于频繁 | 10006 |
| 500 | 服务器内部错误 | 10099 |
| 502 / 503 | 依赖的外部服务（飞书、中台、预览服务）不可用 | 90001–90003 |

### 6.5 前端统一处理

| 情况 | 处理方式 |
| --- | --- |
| `401` + `20002`（Token 过期） | 自动调用刷新接口，成功后重试原请求一次；刷新失败时重新登录（飞书内自动重新免登） |
| `401` + `20001` / `20003` | 直接重新登录 |
| `403` | 提示没有权限 |
| `409` + `10005` | 提示数据已被修改，引导用户刷新 |
| `400` / `422` | 把 `errors` 对应到表单字段，或用弹窗展示 `message` |
| `5xx` | 显示通用错误，并附上 `requestId`，方便反馈 |

---

## 7. 错误码

### 7.1 编码规则

- 共 5 位数字，`0` 表示成功。
- 第 1 位表示模块：`1` 通用、`2` 认证权限、`3` 计划模板、`4` 指标、`5` 分解下发、`6` 填报审核、`7` 调整审批、`8` 文件、`9` 集成。
- 错误码一经发布，**不能改变含义**；不再使用的错误码保留不用，不能复用。

### 7.2 错误码表

| 错误码 | HTTP | 含义 |
| --- | --- | --- |
| 0 | 200 | 成功 |
| 10001 | 400 | 参数校验失败 |
| 10002 | 400 | 请求体格式错误 |
| 10003 | 404 | 资源不存在 |
| 10004 | 409 | 幂等键冲突（相同 Key、不同请求体） |
| 10005 | 409 | 数据已被他人修改（版本冲突） |
| 10006 | 429 | 请求过于频繁 |
| 10099 | 500 | 系统内部错误 |
| 20001 | 401 | 未登录或缺少 Token |
| 20002 | 401 | Token 已过期 |
| 20003 | 401 | Token 无效 |
| 20004 | 403 | 没有操作权限 |
| 20005 | 403 | 没有数据权限（超出本人负责范围或本单元） |
| 20006 | 401 | 飞书免登失败 |
| 20007 | 403 | 账号已停用，或飞书账号未绑定平台用户 |
| 20008 | 401 | 用户名或密码错误 |
| 20009 | 403 | 登录失败次数过多，账号暂时锁定 |
| 30001 | 409 | 计划当前状态不允许此操作 |
| 30002 | 409 | 计划已归档，只能查看 |
| 30003 | 404 | 模板不存在或已停用 |
| 30004 | 422 | 计划起止年份不合法 |
| 40001 | 422 | Excel 导入校验未通过 |
| 40002 | 422 | 各年度目标之和不等于五年总量 |
| 40003 | 422 | A+ 目标之和不等于 A 目标（汇总方式为自动汇总时） |
| 40004 | 409 | 指标已下发，不能删除 |
| 40005 | 409 | 历史保留错误码：指标体系已定稿；新流程不再主动抛出 |
| 40006 | 422 | 层级或量化性质不合法（A+ 必须挂在可量化 A 下；A+ 不能再拆；只有 A+ 可生成新 B；不可量化 A 不设置量化字段） |
| 40007 | 422 | 计量类型与统计口径不匹配（仅适用于可量化指标） |
| 40008 | 409 | 存在下级数据，不能删除（S 下有 A、A 下有 A+） |
| 50001 | 422 | 历史 B 冻结目标加非历史 B 目标低于指标年度目标；等于或超过目标均允许 |
| 50002 | 422 | B 任务没有指定学院项目负责人 |
| 50003 | 409 | 任务已下发 |
| 50004 | 409 | 该年度尚未激活，不能填报 |
| 50005 | 409 | 历史保留错误码：原未定稿不能下发；新流程不再主动抛出 |
| 50006 | 409 | 历史 B 任务只读（`TASK_HISTORICAL_READ_ONLY`），禁止确认接收、填报、审核、调整、补做及其他写操作 |
| 60001 | 409 | 当前状态不允许此操作（新建、提交、撤回、审核）；年度已达标后禁止再次新建或提交 |
| 60002 | 422 | 缺少必须上传的佐证材料 |
| 60003 | 409 | 该年度已核算锁定 |
| 60004 | 422 | 驳回时必须填写审核意见 |
| 60005 | 422 | 认定值不能大于填报值 |
| 60006 | 422 | 填报值与统计口径不匹配（见 3.5） |
| 60007 | 422 | 历史保留错误码：原年度目标上限；现允许超额完成，新流程不再主动抛出 |
| 60008 | 422 | 支出超出指标总预算（`BUDGET_EXCEEDED`），提交与校审通过时各校验一次 |
| 70001 | 422 | 调整数量超过尚未完成的量 |
| 70002 | 422 | 违反守恒规则 |
| 70003 | 422 | 目标年份超出规划期，或早于原年份 |
| 70004 | 409 | 该额度已有进行中的调整申请（额度已冻结） |
| 70005 | 403 | 当前登录人不是这一环节的审批人 |
| 70006 | 422 | 该统计口径不支持此调整类型 |
| 80001 | 422 | 文件格式不支持 |
| 80002 | 413 | 文件超过大小限制 |
| 80003 | 422 | 分片缺失或校验失败 |
| 80004 | 404 | 文件不存在，或签名地址已过期 |
| 80005 | 502 | 文件预览转换失败 |
| 90001 | 502 | 飞书接口调用失败 |
| 90002 | 401 | 飞书回调签名校验失败 |
| 90003 | 503 | 中台接口不可用 |

---

## 8. 文件上传、预览与下载

### 8.1 上传方式

| 方式 | 适用场景 | 接口 |
| --- | --- | --- |
| 直接上传 | ≤ 20 MB | `POST /files`（multipart，字段 `file`、`bizType`） |
| 分片上传 | > 20 MB（视频等），支持断点续传 | 见 8.2 |

### 8.2 分片上传流程

1. `POST /files/multipart/init`，请求体为 `{ fileName, size, mimeType, sha256, bizType }`，返回 `{ uploadId, partSize, partCount, directUpload }`。如果服务器上已有相同 `sha256` 的文件，直接返回 `fileInfo`（秒传）。
2. LOCAL：`PUT /files/multipart/{uploadId}/parts/{partNumber}` 上传分片，分片编号从 1 开始，分片默认 5 MB。
3. MINIO：当 `directUpload=true` 时，逐片调用 `GET /files/multipart/{uploadId}/parts/{partNumber}/upload-url` 获取 `{ url, expiresAt }`，再以 `application/octet-stream` PUT 到该 S3 预签名地址；预签名请求不携带平台 Authorization。
4. `GET /files/multipart/{uploadId}`：返回 `{ uploadedParts, directUpload }` 等会话信息用于断点续传；MINIO 的分片状态以对象存储 `listParts` 为准。
5. `POST /files/multipart/{uploadId}/complete`：合并分片并校验实际大小、魔数和整文件 `sha256`，通过后返回 `fileInfo`；校验失败不写文件元数据。

### 8.3 文件对象 `FileInfo`

```json
{
  "id": "1849000000000000701",
  "fileName": "2026省级教学成果奖获奖文件.pdf",
  "size": 2097152,
  "mimeType": "application/pdf",
  "category": "PDF",
  "bizType": "SUBMISSION_ATTACHMENT",
  "status": "TEMP",
  "transcodeStatus": null,
  "uploadedAt": "2026-10-22T16:20:00+08:00",
  "uploadedBy": { "id": "1849000000000000201", "name": "张三" }
}
```

### 8.4 文件绑定与清理

- 刚上传的文件状态为 `TEMP`。业务数据（填报、调整申请、里程碑）保存时，通过 `fileIds` 引用文件，文件状态变为 `BOUND`。
- `TEMP` 文件超过 24 小时没有被引用，会被自动清理。
- 填报一旦提交，所引用的文件**不能物理删除**；修改材料时，只能在新版本中替换引用，原文件随历史记录保留。

### 8.5 格式与大小（默认值，可在系统参数中修改）

| 分类 `category` | 扩展名 | 单个文件上限 |
| --- | --- | --- |
| `DOCUMENT` | doc、docx、xls、xlsx、ppt、pptx、txt | 50 MB |
| `PDF` | pdf | 50 MB |
| `IMAGE` | jpg、jpeg、png、gif、bmp、webp | 20 MB |
| `VIDEO` | mp4、mov、avi、wmv | 500 MB |
| `ARCHIVE` | zip、rar（不支持在线预览） | 200 MB |

服务端必须**同时**校验扩展名和文件头（魔数），不能只看扩展名。

### 8.6 材料库（跨学院材料统一管理）

材料库把填报、调整、里程碑的材料按所属 A 类指标统一归集，并支持直接上传材料绑定指标（`file_ref.biz_type = INDICATOR`，`file_info.biz_type = INDICATOR_ATTACHMENT`）。

| 接口 | 说明 |
| --- | --- |
| `GET /files/materials/indicators?planId=` | 当前用户可关联的关键产出指标（管理员、校级负责人全部；建设方向负责人为本人的 A；学院负责人为本单元承接任务所属 A）。返回 `{ id, code, name, directionName }`，`directionName` 为所属主要建设方向名称（无方向时为 `null`），用于下拉分组展示 |
| `GET /files/materials?planId=&indicatorId=&unitId=&taskId=&year=&category=&keyword=&page=&pageSize=` | 跨学院材料分页检索，返回材料名、所属 A 指标、所属学院、类型、大小、上传人、上传时间。`taskId` / `year` 为可选精确定位参数：传入时只返回对应 B 任务、对应年度的材料。SUBMISSION 材料仅在填报审核通过（`APPROVED`）后进入材料库 |
| `POST /files/materials/bind` | 请求体 `{ indicatorId, fileIds[] }`，把已上传的 `TEMP` 材料绑定到指标并置为 `BOUND`；仅 ADMIN / SCHOOL_OWNER 可操作，学院负责人须通过任务填报上传佐证材料 |

- 数据范围：管理员、校级负责人可查看全校材料；建设方向负责人仅本人负责 A 的材料；学院负责人仅本单元材料；干事仅已分配任务通过 SUBMISSION / ADJUSTMENT / MILESTONE 真实任务关联的材料，不开放 INDICATOR 直绑材料旁路；文件下载和 ZIP 导出逐文件复用同一范围，越权返回 `20005`。
- 非本人上传的材料不允许绑定（管理员除外），指标必须存在且在当前用户可关联范围内。
- 检索结果中的 `indicator` 一律归集到 A 类层级，历史 A+ 材料也会归并展示。
- 检索由数据库联表完成筛选、数据范围判断、排序和分页，只读取当前页；不得在应用内存加载全量 `file_ref` 后分页。

### 8.7 预览与下载

| 接口 | 返回 |
| --- | --- |
| `GET /files/{fileId}/preview` | `{ previewType, url, expiresAt, renderMode }`。`previewType` 为 `IMAGE` / `PDF` / `OFFICE` / `VIDEO` / `UNSUPPORTED`；`renderMode` 仅 `OFFICE` 有值：`KKFILEVIEW` 外部预览服务内嵌 / `CLIENT` 浏览器内渲染，其余为 `null` |
| `GET /files/{fileId}/download-url` | `{ url, expiresAt }` |

- `url` 是**签名地址**，有效期 10 分钟，只能在有效期内使用；LOCAL 返回后端 HMAC raw 地址，MINIO 返回 S3 预签名 GET。切换存储实现后按 `file_info.storage_type` 读取，历史 LOCAL 文件不受影响。
- 下载接口生成的 LOCAL 地址带 `dl=1`，raw 响应使用 `Content-Disposition: attachment`；预览地址不带该参数并保持 `inline`。MINIO 下载预签名通过 `response-content-disposition=attachment` 返回附件。
- `OFFICE` 未配置 kkFileView 时返回原始签名地址与 `renderMode=CLIENT`，由前端解析 `docx` / `xls` / `xlsx` / `pptx` / `txt`；旧版 `doc` / `ppt` 浏览器无法解析，前端提示下载。配置 kkFileView 时返回其 `onlinePreview` 地址与 `renderMode=KKFILEVIEW`，由 iframe 内嵌。
- 获取预览或下载地址时，服务端都要按业务数据的权限做校验；下载操作写入审计日志。
- 视频文件转码完成前，`transcodeStatus` 为 `PROCESSING`，此时预览接口返回原始文件地址或提示稍后再试。

---

## 9. 枚举字典

前端应通过 `GET /dicts/enums` 一次性获取所有枚举的中文名称，不要在前端写死。响应结构为「枚举名 → (枚举值 → 中文名)」的嵌套对象，如 `{ "PlanStatus": { "DRAFT": "草稿", ... }, ... }`。

| 枚举 | 值 | 中文 |
| --- | --- | --- |
| `PlanStatus` 计划状态 | `DRAFT` / `ACTIVE` / `ARCHIVED` | 草稿 / 执行中 / 已归档 |
| `PlanSource` 新建方式 | `BLANK` / `TEMPLATE` / `COPY` | 空白 / 从模板 / 复制计划 |
| `SubjectType` 主体 | `SCHOOL` / `MAJOR_GROUP` | 校级 / 专业群 |
| `IndicatorLevel` 层级 | `A` / `A_PLUS` / `B` | A 类（校级原始任务）/ A+ 类（唯一可分解指标）/ B 类（执行单元任务） |
| `IndicatorNature` 指标性质 | `CONSTRAINT` / `DEVELOPMENT` | 约束性 / 发展性 |
| `MeasureType` 计量类型 | `NUMBER` / `BOOLEAN` / `PERCENT_QUANTIFIABLE` / `PERCENT_DIRECT` | 数值 / 是否 / 百分比-可量化 / 百分比-不可量化 |
| `StatCaliber` 统计口径 | `INCREMENT` / `STOCK` / `GROWTH` / `RATIO` / `DIRECT_PERCENT` / `BOOLEAN` | 增量累计型 / 存量时点型 / 增长率型 / 占比型 / 直填百分比型 / 是否型 |
| `TargetDirection` 达成方向 | `HIGHER_BETTER` / `LOWER_BETTER` | 越大越好 / 越小越好 |
| `RollupMode` 汇总方式 | `AUTO_SUM` / `MANUAL` | 自动汇总 / 手工认定 |
| `OrgUnitType` 执行单元类型 | `COLLEGE` / `INTERNATIONAL_COLLEGE` / `MARXISM_COLLEGE` / `SCHOOL_OFFICE` | 二级学院 / 国际学院 / 马克思主义学院 / 校办公室 |
| `Role` 角色 | `ADMIN` / `LEADER` / `SCHOOL_OWNER` / `UNIT_OWNER` / `STAFF` | 平台管理员 / 校级负责人 / 建设方向负责人 / 学院项目负责人 / 干事 |
| `TaskStatus` B 任务状态 | `PENDING_DISTRIBUTION` / `DISTRIBUTED` / `IN_PROGRESS` / `TRANSFERRED_OUT` / `CLOSED` | 待下发 / 已下发 / 执行中 / 已全部转出 / 已结束 |
| `TaskYearStatus` B 年度状态 | `NOT_ACTIVATED` / `IN_PROGRESS` / `PENDING_REVIEW` / `ADJUSTING` / `ACHIEVED` / `NOT_ACHIEVED` / `MAKEUP_PENDING` / `MADE_UP` | 未激活 / 进行中 / 待审核 / 调整审批中 / 已达标 / 未达标 / 待补做 / 已补做 |
| `SubmissionStatus` 填报状态 | `DRAFT` / `PENDING_REVIEW` / `APPROVED` / `REJECTED` / `WITHDRAWN` | 草稿 / 待审核 / 已通过 / 已驳回 / 已撤回 |
| `ReviewResult` 审核结果 | `APPROVED` / `REJECTED` | 通过 / 驳回 |
| `ReviewNode` 审核节点 | `UNIT_REVIEW` / `LEADER_REVIEW` | 学院负责人审核 / 校级负责人审核；历史单级审核记录的节点为 `null` |
| `SubmitterRole` 填报流程来源 | `STAFF` / `UNIT_OWNER` | 干事两级审核 / 学院负责人直送校级审核 |
| `AdjustmentType` 调整类型 | `POSTPONE` / `TRANSFER` / `POSTPONE_TRANSFER` / `TARGET_CHANGE` | 延期 / 转移 / 延期 + 转移 / 目标调整 |
| `AdjustmentStatus` 调整状态 | `PENDING_OWNER_REVIEW` / `PENDING_RECEIVER_CONFIRM` / `PENDING_LEADER_APPROVAL` / `APPROVED` / `REJECTED` / `WITHDRAWN` | 待初审 / 待接收方确认 / 待校级负责人审批 / 已生效 / 已驳回 / 已撤回 |
| `ApprovalNode` 审批环节 | `OWNER_REVIEW` / `RECEIVER_CONFIRM` / `LEADER_APPROVAL` | 建设方向负责人初审 / 接收方确认 / 校级负责人审批 |
| `Decision` 审批决定 | `APPROVE` / `REJECT` | 同意 / 驳回（拒绝） |
| `MilestoneStatus` 里程碑状态 | `NOT_STARTED` / `IN_PROGRESS` / `COMPLETED` / `OVERDUE` / `POSTPONED` | 未开始 / 进行中 / 已完成 / 逾期 / 已延期 |
| `FileBizType` 文件用途 | `SUBMISSION_ATTACHMENT` / `ADJUSTMENT_ATTACHMENT` / `MILESTONE_ATTACHMENT` / `INDICATOR_ATTACHMENT` / `TRAINING_ATTACHMENT` / `IMPORT_FILE` / `BUDGET_ATTACHMENT` | 填报材料 / 调整附件 / 里程碑附件 / 指标材料 / 培训项目附件 / 导入文件 / 预算佐证 |
| `FileRefType` 文件引用业务类型 | `SUBMISSION` / `ADJUSTMENT` / `MILESTONE` / `INDICATOR` / `TRAINING_PROJECT` / `SUBMISSION_BUDGET` | 填报 / 调整 / 里程碑 / 指标材料 / 培训项目 / 填报预算佐证 |
| `FileCategory` 文件分类 | `DOCUMENT` / `PDF` / `IMAGE` / `VIDEO` / `ARCHIVE` | 文档 / PDF / 图片 / 视频 / 压缩包 |
| `PreviewType` 预览方式 | `IMAGE` / `PDF` / `OFFICE` / `VIDEO` / `UNSUPPORTED` | — |
| `ExportType` 导出类型 | `INDICATORS` / `TASKS` / `STATS_REPORT` / `SETTLEMENT` / `AUDIT_LOGS` / `MATERIAL_ZIP` | 指标体系 / B 任务 / 统计报表 / 核算结果 / 操作日志 / 材料 ZIP |
| `JobStatus` 异步任务状态 | `PENDING` / `RUNNING` / `SUCCEEDED` / `FAILED` | 排队中 / 执行中 / 成功 / 失败 |
| `NotificationType` 通知类型 | `TASK_DISTRIBUTED` / `DEADLINE_REMINDER` / `REVIEW_RESULT` / `REVIEW_TODO` / `ADJUSTMENT_TODO` / `ADJUSTMENT_RESULT` / `WARNING` | 任务下发 / 截止提醒 / 审核结果 / 审核待办汇总 / 调整待办 / 调整结果 / 预警 |
| `AuditAction` 日志动作 | `LOGIN` / `CREATE` / `UPDATE` / `DELETE` / `IMPORT` / `EXPORT` / `FINALIZE` / `DISTRIBUTE` / `ACCEPT` / `SUBMIT` / `WITHDRAW` / `REVIEW` / `ADJUST_APPLY` / `ADJUST_DECIDE` / `SETTLE` / `UNLOCK` / `PERMISSION_CHANGE` / `FILE_DOWNLOAD` / `FILE_PREVIEW` / `SYNC_ORG` | — |
| `ClientType` 客户端 | `WEB` / `FEISHU_PC` / `FEISHU_MOBILE` / `SCREEN` | — |
| `PlanYearStatus` 计划年度状态 | `NOT_ACTIVATED` / `ACTIVE` / `LOCKED` | 未激活 / 已激活 / 已核算锁定 |
| `IndicatorStatus` 指标状态 | `DRAFT` / `FINALIZED` / `DISTRIBUTED` | 草稿 / 历史已定稿（仅兼容，按未下发处理）/ 已下发；新流程不再写入 FINALIZED |
| `MakeupStatus` 补做状态 | `PENDING` / `DONE` / `CANCELLED` | 待补做 / 已补做 / 已取消 |
| `FileStatus` 文件状态 | `TEMP` / `BOUND` | 临时 / 已绑定 |
| `StorageType` 存储类型 | `LOCAL` / `MINIO` | 本地 / 对象存储 |
| `PushStatus` 推送状态 | `PENDING` / `SENT` / `FAILED` / `SKIPPED` | 待推送 / 已推送 / 推送失败 / 无需推送 |
| `AchieveStatus` 达成状态 | `NOT_STARTED` / `IN_PROGRESS` / `ACHIEVED` / `EXCEEDED` / `NOT_ACHIEVED` / `LAGGING` | 未开始 / 进行中 / 已达成 / 超额达成 / 未达成 / 进度滞后 |
| `TranscodeStatus` 转码状态 | `PROCESSING` / `SUCCEEDED` / `FAILED` | 转码中 / 成功 / 失败 |
| `UploadSessionStatus` 上传会话状态 | `UPLOADING` / `COMPLETED` / `EXPIRED` | 上传中 / 已完成 / 已过期 |
| `FeishuEventStatus` 飞书事件处理状态 | `RECEIVED` / `PROCESSED` / `FAILED` | 已接收 / 已处理 / 处理失败 |

`TASK_DISTRIBUTED` 为兼容保留的通知类型：现行学院任务下发不生成学院负责人通知；该类型用于历史任务下发记录及新增干事任务分配通知。干事分配通知链接为 `/tasks/{taskId}/submit`，去重键为 `TASK_STAFF_ASSIGNED:{taskId}:{staffId}:{taskStaffId}`。

**计量类型与统计口径的合法组合**（不符合时返回 `40007`）：

| MeasureType | 允许的 StatCaliber |
| --- | --- |
| `NUMBER` | `INCREMENT`、`STOCK` |
| `BOOLEAN` | `BOOLEAN` |
| `PERCENT_QUANTIFIABLE` | `GROWTH`、`RATIO` |
| `PERCENT_DIRECT` | `DIRECT_PERCENT` |

**调整类型与统计口径的适用关系**（不符合时返回 `70006`，对应需求文档 5.6.1）：

| AdjustmentType | 适用的 StatCaliber |
| --- | --- |
| `POSTPONE` | `INCREMENT`、`BOOLEAN`（是否型为修改计划完成年份） |
| `TRANSFER` / `POSTPONE_TRANSFER` | `INCREMENT` |
| `TARGET_CHANGE` | 全部口径（仅限管理员发起） |

**执行单元初始化数据**（名称与资格来自需求文档 2.1；V17 后 `code` 统一为数字并用于新 B 任务编号，上线后不能修改）：初始 `isEnabled` 均为 `true`，但只有同时满足 `isEnabled=true`、`isBAssignable=true` 的单元才能承接新 B。后续资格由系统管理配置，不得写死编码。

| code | name | type | isBAssignable |
| --- | --- | --- | :-: |
| `01` | 智能产业学院 | `COLLEGE` | true |
| `02` | 数字金融产业学院 | `COLLEGE` | true |
| `03` | 数字影视传媒产业学院 | `COLLEGE` | true |
| `04` | 数据产业学院 | `COLLEGE` | true |
| `05` | 游戏产业学院 | `COLLEGE` | true |
| `06` | 智能建造产业学院 | `COLLEGE` | true |
| `07` | 现代通信产业学院 | `COLLEGE` | true |
| `08` | 未来技术产业学院 | `COLLEGE` | true |
| `09` | 国际学院 | `INTERNATIONAL_COLLEGE` | false |
| `10` | 马克思主义学院 | `MARXISM_COLLEGE` | false |
| `11` | 校办公室 | `SCHOOL_OFFICE` | false |

---

## 10. 审计日志约定

- 所有写操作（`POST` / `PUT` / `PATCH` / `DELETE`）、导出和文件下载，都由**服务端统一自动记录**，前端不需要调用记录日志的接口。
- 日志字段：`id`、`occurredAt`、`operator`（UserRef）、`roles`、`unit`、`action`（AuditAction）、`resourceType`、`resourceId`、`resourceCode`、`before`（JSON）、`after`（JSON）、`stakeholders`（相关干系人 UserRef 数组）、`reason`、`result`（SUCCESS / FAILED）、`errorMessage`（失败原因）、`clientType`、`ip`、`requestId`。
- 失败操作同样留痕：`result=FAILED` 且 `errorMessage` 记录业务失败原因（≤500 字），失败日志在独立事务写入，业务回滚不影响；成功操作 `result=SUCCESS`，存量历史日志默认成功。
- 未配置前后快照的写操作，自动以请求体作为兜底快照（密码 / 验证码剔除、手机号脱敏，超长请求体不记录），保证详情可读。
- 以下**敏感操作**的请求体中必须带 `reason`（原因，≤ 500 字），否则返回 `10001`：
  - 年度数据解锁；
  - 管理员代填；
  - 目标调整（`TARGET_CHANGE`）；
  - 修改用户角色。
- 管理员代审的 `reason` 为选填，未填写不阻断审核；填写时仍按原规则写入审计日志。
- 日志只能追加，不提供修改和删除接口。
- 日志中**不得**记录密码、Token、验证码；手机号等个人信息需要脱敏。

---

## 11. 飞书集成约定

| 项目 | 约定 |
| --- | --- |
| 免登 | 见 4.1；`code` 只能使用一次，后端换取用户身份后立即作废 |
| 事件回调 | `POST /api/v1/integrations/feishu/events`。不使用平台 Token，按飞书开放平台的规则校验签名和 Verification Token，并处理 `url_verification`；**3 秒内**返回，耗时的处理放到异步执行；按 `event_id` 去重 |
| 卡片交互回调 | `POST /api/v1/integrations/feishu/card-actions`（P1，例如在消息卡片上直接“确认接收”）。校验规则同上，业务操作仍按第 4 章校验权限 |
| 消息推送 | 由服务端主动发送应用消息或卡片。消息里的链接通过飞书 AppLink 打开平台网页应用中的对应页面（具体格式以飞书开放平台文档为准） |
| 组织同步 | `POST /integrations/feishu/sync-org`（P1，管理员手动触发），也可以定时同步；同步结果写入审计日志 |
| 双高管理平台机器人 | 进度提醒默认每天 08:45、校级待办汇总默认每天 09:00，时区 `Asia/Shanghai`；通知使用 `dedup_key` 持久化去重，手动执行与定时任务共用同一去重规则；任务下发不通知学院负责人，新增干事分配仅通知新增干事 |
| 机器人调度开关 | `sys_setting` 的 `feishu.botEnabled` 为业务调度持久化开关，V41 初始 `false`；复用 `PATCH /settings` 携带当前 version。关闭时自动进度提醒和校级待办汇总均跳过，手动执行及既有通知保留；不会修改 `feishu.pushEnabled` |
| 消息推送开关 | `sys_setting` 的 `feishu.pushEnabled` 为持久化总开关，V39 初始 `false`；复用 `PATCH /settings` 携带当前 version。关闭时轮询、单条抢占和实际发送前均停止，消息保持 PENDING；开启后待推送消息将真实发送 |
| 失败处理 | 飞书接口调用失败时按指数退避最多重试 3 次；消息推送失败不影响主业务，只记录日志，站内待办照常生成。发送前重新检查接收人启用、删除和绑定状态；推送采用 CAS 租约及通知 ID 稳定 UUID 防止重复发送 |

---

## 12. 版本与兼容

- 主版本号写在 URL 中（`/api/v1`）。
- **兼容性变更**可以直接在 v1 中发布：新增接口、新增可选参数、新增响应字段、新增枚举值、新增错误码。
- **不兼容变更**必须升级为 v2：删除或改名字段、修改字段类型或含义、新增必填参数、修改错误码含义。
- 旧版本在新版本上线后至少保留 **6 个月**；即将下线的接口在响应头中返回 `Deprecation: true` 和 `Sunset: {日期}`。
- 前端必须容忍**未知字段**和**未知枚举值**。

---

## 13. 安全约定

| 项目 | 约定 |
| --- | --- |
| 传输 | 全站 HTTPS，开启 HSTS |
| 跨域 | 只允许白名单中的来源（平台域名、飞书网页应用域名） |
| Token | JWT 签名密钥要定期轮换；Token 不写入日志和 URL |
| 登录保护 | 同一账号连续失败 5 次，锁定 15 分钟（`20009`）；账号密码登录需要图形验证码 |
| 频率限制 | 登录：每个 IP 每分钟 10 次；普通接口：每个用户每分钟 300 次；导出：每个用户每分钟 5 次；超过时返回 `429` |
| 越权防护 | 每次按 ID 访问资源，都要校验数据范围（见 4.3），防止通过修改 ID 访问他人数据 |
| 输入输出 | 只接受纯文本；数据库访问使用参数化查询；前端渲染时进行转义 |
| 文件 | 扩展名白名单 + 文件头校验；通过签名地址访问；建议做病毒扫描（P1） |
| 敏感信息 | 响应和日志中的手机号、证件号等需要脱敏 |

---

## 14. 接口文档与联调

- 后端通过代码注解生成 **OpenAPI 3** 文档。开发和测试环境开放 `/api/v1/openapi.json` 和 Swagger UI，**生产环境关闭**。
- 每个接口的文档必须包括：功能说明、所需权限码、数据范围、请求和响应示例、可能返回的错误码、是否需要 `Idempotency-Key` 和 `version`。
- 接口新增或变更，需要先更新 OpenAPI 文档并通知前端，再提交代码。
- 前端可以基于 OpenAPI 文档生成类型定义和 Mock 数据，进行并行开发。

---

## 15. 接口资源清单（草案）

> 说明：所有路径都省略 `/api/v1` 前缀。“权限”列只是概要，详细规则见需求文档 3.2 节和本文 4.3 节。⚡ 表示必须带 `Idempotency-Key`。

### 15.1 认证（M0）

| 方法 | 路径 | 说明 | 权限 |
| --- | --- | --- | --- |
| GET | `/api/callback`（完整路径，不加 `/api/v1`） | 飞书 OAuth 授权结果回调；接收 `code`、`state`、`error`、`error_description`，302 跳转 `/login/feishu-callback`，不直接返回 Token | 公开 |
| POST | `/auth/feishu/login` | 飞书免登，用 `code` 换取 Token；未配置飞书或身份核验失败 20006，账号停用 / 已绑他人 20006/20007 | 公开 |
| GET | `/auth/feishu/authorize-url` | 获取浏览器的飞书授权跳转地址（可选 `state` 查询参数）；未配置飞书 20006 | 公开 |
| GET | `/auth/feishu/config` | 飞书集成可用性 `{ enabled }`；`false` 时前端自动隐藏飞书入口（登录前可查） | 公开 |
| POST | `/auth/login` | 账号密码登录 | 公开 |
| POST | `/auth/refresh` | 刷新 Token | 公开（带 refreshToken） |
| POST | `/auth/logout` | 退出登录 | 已登录 |
| GET | `/auth/me` | 当前用户、角色、权限码、数据范围；`passwordChangeRequired` 表示当前密码仍匹配初始密码，PC 据此显示单次安全提醒，知悉状态由前端按账号在当前浏览器记录 | 已登录 |
| POST | `/auth/change-password` | 当前用户自助修改密码 `{ password, confirmPassword }`；两项均为 8–64 位且必须一致，新密码不能仍为初始密码；成功后清除登录锁定并吊销该用户全部 refreshToken，审计不记录密码或哈希 | 已登录 |

### 15.2 计划与模板（M1）

| 方法 | 路径 | 说明 | 权限 |
| --- | --- | --- | --- |
| GET | `/plans` | 计划列表（首页卡片，含整体完成率） | 已登录 |
| POST | `/plans` | 新建 INDICATOR 计划（`source`：BLANK / TEMPLATE / COPY）后直接返回 ACTIVE，全部规划年度均为 ACTIVE，并同步已下发非历史任务年度；不再需要单独启动。五年任务一次下发，后续填报年度随服务器自然年自动接续，PC 不再采集 `settleDeadline`，该字段仅历史兼容 | `plan:manage` |
| GET | `/plans/{planId}` | 计划详情 | 已登录 |
| PATCH | `/plans/{planId}` | 修改计划属性 | `plan:manage` |
| POST | `/plans/{planId}/activate` | 启动既有 DRAFT 计划；INDICATOR 同时激活全部规划年度，TRAINING 仅将状态改为 ACTIVE，不生成 plan_year、指标或任务；新建 INDICATOR 无需调用 | `plan:manage` |
| POST | `/plans/{planId}/archive` | 归档 INDICATOR / TRAINING；培训归档后保存、提交和审核返回 30002，历史详情与导出只读保留 | `plan:manage` |
| DELETE | `/plans/{planId}` | 删除草稿或已归档计划（逻辑删除）；请求体 `{ version, reason }`，执行中计划须先归档；TRAINING 同事务级联逻辑删除 training_sheet / training_project，并清理 training_sheet_staff 与项目附件引用，保留 training_review 和审计 | `plan:manage` |
| POST | `/plans/{planId}/save-as-template` | 另存为模板 | `plan:manage` |
| GET | `/templates` | 模板列表 | `plan:manage` |
| GET / PATCH | `/templates/{templateId}` | 模板详情 / 修改 | `plan:manage` |
| POST | `/templates/{templateId}/copy` | 复制模板 | `plan:manage` |
| POST | `/templates/{templateId}/disable` / `enable` | 停用 / 启用 | `plan:manage` |

> `GET /plans` 只返回当前用户可见计划。卡片项包含 `planType`、`completionRate`、`indicatorCountA`、`indicatorCountAPlus`、`taskCountB`、`createdAt`、`updatedAt`、`version`；`version` 用于计划启动、归档和删除的乐观锁校验。`planType` 为 INDICATOR / TRAINING，存量默认 INDICATOR。TRAINING 的完成率和指标任务数不计算，旧指标详情、模板复制、分解下发、填报审核、调整、年度及统计操作统一拒绝，但允许通过专用状态动作 `/plans/{planId}/activate` 启动既有培训草稿。数量与完成率仅统计当前用户可见的 INDICATOR 范围，`updatedAt` 为空时回退 `createdAt`，无有效完成率基数时 `completionRate=null`。跨范围直访 `GET /plans/{planId}` 返回 `403` + `20005`。
>
> 模板后台快照必须保留 S 及 A 归属，供另存、复制计划和复制模板使用；模板结构、原始 JSON 预览及普通业务导出不得暴露 S 名称、`directionId` 或方向树。S 数据只由后台复制逻辑携带，不提供对外方向维度。

### 15.3 指标体系（M2）

| 方法 | 路径 | 说明 | 权限 |
| --- | --- | --- | --- |
| GET | `/plans/{planId}/indicators` | 指标列表；`view=tree` 返回 A → A+ 树；可按 `level`、`isQuantifiable`、`ownerId`、`keyword` 过滤，不支持 S/方向过滤；节点携带 `directionId`、`directionName` 仅供指标总表按主要建设方向分组展示，不用于方向统计 | 已登录（按数据范围） |
| POST | `/plans/{planId}/indicators` | 新增 A（带 `isQuantifiable`），或在可量化 A 下新增 A+（必须带 `parentId`）；不可量化 A 只校验基础字段；A 的 `code` 为空时按所属方向生成 A01、B01…，未分配方向暂用 A 系列 | `indicator:edit` |
| POST ⚡ | `/plans/{planId}/indicators/{parentId}/decomposition` | 一页式分解：请求 `{ indicator, rows }`，在一个事务中新建 A+、保存年度目标和 B 草稿，响应 `{ aPlus, allocation }`；任一步失败整体回滚，不下发、不通知学院 | `indicator:edit` + `allocation:edit` + 负责人数据范围 |
| GET | `/indicators/{indicatorId}` | 指标详情（含量化指标的年度目标、下属 A+，以及 `bSummaries`）；不返回 S 信息 | 按数据范围 |
| PATCH | `/indicators/{indicatorId}` | 修改指标（带 `version`）；不可量化 A 仅可修改名称、性质、说明、负责人，S 归属须走系统管理接口 | `indicator:edit` |
| DELETE | `/indicators/{indicatorId}` | 删除（未下发时才可以） | `indicator:edit` |
| PUT | `/indicators/{indicatorId}/year-targets` | 设置可量化 A / A+ 的五年总量和年度目标；不可量化 A 返回 40006 | `indicator:edit` |
| PUT ⚡ | `/indicators/{indicatorId}/year-targets/{year}/manual-value` | MANUAL 汇总可量化 A 的人工认定 `{ value, note?, version }`：认定值即该年 A 完成值并重算达成状态；年度未激活 50004、已锁定 60003（阶段 8 补录） | `indicator:edit` + 负责人数据范围 |
| PUT ⚡ | `/indicators/{indicatorId}/budget` | 维护 A 级总预算 `{ version, totalBudget, reason }`：单位万元，非负且最多两位小数，`null` 清除；`reason` 必填 ≤500 字；不能低于已认定支出（10001）；非 A 返回 40006，计划归档返回 30002，越权 20005；不受已下发指标编辑保护限制；返回指标 Detail | `indicator:budget` + 负责人数据范围 |
| GET | `/indicators/{indicatorId}/budget` | 预算明细 `{ totalBudget, spentBudget, expenses }`，支持 `page`、`pageSize`、`year`；支出明细为该 A 下（含历史 A+ 归集）所有填了支出的填报记录，按当前用户可见任务过滤；`spentBudget` 为校审 APPROVED 认定支出合计，无则 0 | 按数据范围 |
| GET | `/plans/{planId}/indicators/import-template` | 下载 Excel 导入模板（含 `isQuantifiable`，不含 S 展示列；S 归属由系统管理维护） | `indicator:edit` |
| POST | `/plans/{planId}/indicators/import-preview` | 上传 Excel，返回 `importId`、逐行解析结果和错误 | `indicator:edit` |
| POST ⚡ | `/plans/{planId}/indicators/import-confirm` | 确认导入 `{ importId }` | `indicator:edit` |

> 非量化 A 的 `measureType`、`statCaliber`、`unit`、`targetDirection`、`rollupMode`、`baselineValue`、`totalTarget`、`yearTargets`、材料要求等量化字段均返回 `null`（数组按 3.2 返回 `[]`），不得用于分解、下发、填报、审核、核算或完成率计算。系统不设定稿接口；DRAFT 与历史 FINALIZED 的未下发指标均可维护。S 结构与 A 归属在自身或下属已下发后锁定，S 总负责人可在执行期更换。
>
> 预算只设在 A 级（`indicator.total_budget`，万元，可空 = 未设置），A+ 与 B 不设预算；不做年度预算分解，不做独立预算调整审批。指标树节点与 Detail 同时返回 `totalBudget` / `spentBudget`（A+ 为 `null`）。支出明细项返回 `submissionId` / `taskCode` / `unit` / `year` / `expenseAmount` / `approvedExpenseAmount` / `status` / `submittedAt` / `submittedBy` / `reviewedAt` / `budgetFiles`。

### 15.4 分解与下发（M3）

| 方法 | 路径 | 说明 | 权限 |
| --- | --- | --- | --- |
| GET | `/indicators/{indicatorId}/allocation` | 仅获取 A+ 的分解矩阵：合格执行单元 × 年度、历史冻结目标及合计校验结果；其他层级返回 40006 | `allocation:edit` |
| PUT | `/indicators/{indicatorId}/allocation` | 保存非历史 B 草稿，允许合计不足或超额；已下发指标可追加合格学院，新增行须启用且 `isBAssignable=true`；历史及已生效任务必须原样保留，不得改负责人、改目标或删除 | `allocation:edit` |
| POST ⚡ | `/plans/{planId}/distribute` | DRAFT 与历史 FINALIZED 均可直接下发；`indicatorIds` 为空时处理全部可下发 A+。下发前依次复核完整性（10001）、年度目标五年守恒（40002）、A/A+ 拆分守恒（40003）、B 分解平衡（50001）及学院负责人（50002），并再次校验单元资格；已下发指标存在追加的待下发 B 时仅处理新任务，无待办对象幂等跳过。下发成功后，计划年度已激活的年份其 `task_year.year_status` 同步置为 `IN_PROGRESS`，学院可直接填报 | `task:distribute` |
| POST ⚡ | `/plans/{planId}/years/{year}/activate` | 历史兼容接口；现行 INDICATOR 创建时全部年度已激活，无需逐年调用。对既有未激活年度激活后，该年已下发非历史任务转为进行中，重复激活幂等；历史任务跳过且不生成待办或提醒 | `settlement:manage` |
| GET | `/tasks` | B 任务列表（可按 `planId`、`unitId`、`indicatorId`、`year`、`status`、`yearStatus`、`isHistorical` 过滤），每项返回 `isHistorical`；同时返回 `displayYear/latestSubmissionId/latestSubmissionStatus/fileCount/requiredFileCount` 材料摘要，供工作台定位展示年度最新填报及材料缺口；`adjustableAmount` 为 INCREMENT 展示年度剩余可调整量（目标 − 已认定 − 已冻结），其他口径为 null；学院端可见本单元全部任务，`PENDING_DISTRIBUTION` 任务仅只读展示，不能填报 | 按数据范围 |
| GET | `/tasks/{taskId}` | B 任务详情（各年度目标、完成值、状态、`isHistorical`）；历史任务及既有记录只读可见；待下发任务可查看但不可填报；另返回当前 `staff`、同学院负责人可选择的本学院 `assignableStaff` 和 `canAssignStaff` | 按数据范围 |
| PUT | `/tasks/{taskId}/staff` | 整体保存任务干事 `{ staffIds, version }`，支持多人、部分或全部移除；同学院任一 UNIT_OWNER 均可操作，候选人必须是属于任务单元的启用纯 STAFF，不受任务负责人和干事创建人限制；差异合并，实际变化时任务版本只推进一次并记录前后 staffIds 审计，不修改 owner、目标和年度状态；仅新增关系通知对应干事，未变化、仅移除或校验失败不通知 | 同学院 UNIT_OWNER |
| POST ⚡ | `/tasks/{taskId}/accept` | 历史兼容接口；现行学院角色不再分配此权限，下发后无需接收即可按年度状态填报 | `task:accept` |
| POST ⚡ | `/task-completion-links` | 创建任务完成进度直接关联，请求 `{ taskAId, taskBId, sourceNote? }`；ID 按字符串传输，来源说明不超过 500 字；允许跨计划，双方须为非历史任务且统计口径一致，同一任务自关联或重复活跃关联返回 10001；建联后立即双向重算各年度既有审核进度 | `system:manage` |
| GET | `/task-completion-links` | 关联列表；可选 `taskId` 过滤任一侧包含该任务的直接关联 | `system:manage` |
| POST ⚡ | `/indicator-links` | 创建跨计划相同任务指标关联，请求 `{ sourceIndicatorId, linkedIndicatorId, sourceNote? }`；双方须为不同计划、统计口径一致的 A 级指标，任一方已存在活跃关联返回 10001；关联指标同执行单元任务写入 `linkedSourceTaskId` 成为镜像任务并自动建立/复用完成值直接关联，存在未通过填报时拒绝；返回关联视图（含计划名、指标编号与名称） | `system:manage` |
| GET | `/indicator-links` | 指标关联列表；可选 `planId` 或 `indicatorId` 过滤，无参数时按当前账号可见计划过滤 | 已登录（按计划数据范围） |
| DELETE | `/indicator-links/{linkId}` | 解除指标关联，请求 `{ version, reason }`（原因必填，版本冲突 10005）；清空镜像任务的 `linkedSourceTaskId`，保留既有完成值直接关联 | `system:manage` |

> 任务干事整体保存示例：`PUT /tasks/1930000000000000001`，请求体 `{ "staffIds": ["1930000000000000101", "1930000000000000102"], "version": 3 }`；全部移除时 `staffIds` 传 `[]`。响应为更新后的任务详情。任务版本冲突返回 `409 + 10005`，非同学院 UNIT_OWNER 或候选人不符合启用、纯 STAFF 和任务单元要求时整体拒绝，不产生部分分配。
>
> 分解预览、草稿保存、下发和转移接收必须共用同一套 `isEnabled && isBAssignable` 校验，初始前 8 个二级学院（现行编码 01–08）合格，但接口不得按编码硬编码。历史 B 不出现在可编辑矩阵行中，其目标作为只读冻结基数参与守恒；历史任务详情、目标、已审核完成值、快照和审计不删除、不重编号。
>
> 历史 B 的确认接收、填报写入、提交、撤回、单笔/批量审核、调整发起或处理、补做及年度批处理写入，均由服务端统一返回 `409 + 50006（TASK_HISTORICAL_READ_ONLY）`；批量请求混入历史任务时不得部分写入。历史记录查询不受此限制。
>
> 创建完成进度关联时，按年度双侧重算双方既有审核进度；后续任一侧审核通过或驳回后，同时重算自身及直接关联任务的相同年度。候选仅取自身与直接邻居的 `ownActual*`，按统计口径和达成方向选择较优一份而不相加，再按本任务目标计算有效 `actual*`、`completionRate` 和 `isAchieved`，并刷新五年累计及 B→A 汇总。部分进度通过 `linkedSourceTaskYearId` 记录来源，仅关联值使本任务达标时设置 `linkedAchieved=true`；待审核不增加进度，来源下降或失效可回退。关联不生成填报、认定、材料或审核记录，也不读取邻居有效值继续传播。
>
> 指标关联后，镜像任务（`task.linkedSourceTaskId` 非空）不再重复下发与填报：`GET /tasks`、工作台、待办和提醒默认排除镜像任务，`GET /indicators/{id}` 的 `bSummaries` 与甘特图按非镜像任务返回；对镜像任务发起填报、编辑、提交、撤回、审核、干事分配、接收、调整、里程碑或依赖等写操作统一返回 10001；分解矩阵仍返回镜像行（`linked=true`，只读并参与合计），禁止修改、移出或为同单元新增重复行。镜像任务的 `task_year` 继续参与统计汇总，完成值通过既有直接关联同步。指标树节点与详情新增 `linkedFrom`（`linkId / planId / planName / indicatorId / code / name / sourceNote`），关联指标非空，主指标为 null。V48 已按既有跨计划任务关联回填 23 组指标关联（计划 1 为主指标、计划 2 为关联指标）并标记镜像任务。

### 15.5 填报（M4）与审核（M5）

| 方法 | 路径 | 说明 | 权限 |
| --- | --- | --- | --- |
| GET | `/tasks/{taskId}/submissions` | 某 B 任务的填报记录；历史任务既有记录仍可读 | 按数据范围 |
| POST | `/tasks/{taskId}/submissions` | 新建非历史任务填报草稿；历史任务禁止；顶层可带 `expenseAmount`（万元，≥0 最多两位小数，可空）与 `budgetFileIds`（预算佐证） | `submission:submit` |
| GET | `/submissions/{submissionId}` | 填报详情（含材料、审核记录）；历史记录只读 | 按数据范围 |
| PATCH | `/submissions/{submissionId}` | 修改非历史任务的草稿或被驳回填报；历史任务禁止；`expenseAmount` / `budgetFileIds` 规则同新建 | `submission:submit` |
| DELETE | `/submissions/{submissionId}` | 删除非历史任务的草稿；历史任务禁止 | `submission:submit` |
| POST ⚡ | `/submissions/{submissionId}/submit` | 提交非历史任务审核；STAFF 进入 UNIT_REVIEW，UNIT_OWNER 或管理员代填进入 LEADER_REVIEW；历史任务禁止 | `submission:submit` |
| POST ⚡ | `/submissions/{submissionId}/withdraw` | 撤回非历史任务的待审核填报，UNIT_REVIEW / LEADER_REVIEW 均可；重提按填报身份从头审核；历史任务禁止 | `submission:submit` |
| GET | `/plans/{planId}/submissions/uploads?year=` | 当年已上传指标清单：返回指标、学院、上传人、时间、状态及当前审核节点；历史 A+ 归一到所属 A 展示 | 按数据范围 |
| GET | `/reviews/pending` | 当前用户可处理的待审核列表，支持 `reviewNode` 过滤；LEADER 仅校审，UNIT_OWNER 仅本人任务且归属干事的院审，ADMIN 可看两级，多角色取并集；不包含历史及已终止记录 | `submission:review` |
| GET | `/reviews/history` | 历史审核只读列表，仅 APPROVED / REJECTED，支持 `status`、`planId`、`indicatorId`、`unitId`、`year`、`keyword`、`submittedAtFrom/To` 和分页，默认审核时间倒序；ADMIN / LEADER 全校，UNIT_OWNER 限本人任务及归属干事，不能按已清空的 currentReviewNode 过滤；材料详情继续使用 `/submissions/{id}` 逐 ID 校验 | `submission:review` |
| POST ⚡ | `/submissions/{submissionId}/review` | 按数据库当前节点审核：`{ result, comment, approvedValue?, approvedExpenseAmount? }`；院审通过转校审且不计完成值，校审通过才 APPROVED 并重算；两级均可核减，校审默认继承院审认定值且不能调高；认定支出核减规则见下方说明；历史任务禁止 | `submission:review` |
| POST ⚡ | `/submissions/batch-review` | 按各记录当前节点批量通过，校审沿用院审认定值；仅接受非历史任务，混入历史或已终止记录时不得写入 | `submission:review` |

> 填报列表和详情返回 `submitterRole`、`currentReviewNode`，审核记录返回 `reviewNode`。`PENDING_REVIEW + UNIT_REVIEW` 表示待学院负责人审核，`PENDING_REVIEW + LEADER_REVIEW` 表示待校级负责人审核；非待审状态的 `currentReviewNode=null`。初审暂存 `approvedValue` 但不计完成值，终审继承并可继续核减。历史单级审核记录的 `reviewNode=null`。
>
> 终审通过但未达到年度目标时，任务年度恢复为 `IN_PROGRESS`，可再次新建独立填报；达到或超过目标后为 `ACHIEVED`，新建草稿及提交达标前遗留草稿均返回 `409 + 60001`。提交和审核允许完成值超过年度目标，完成率可大于 100%，不再进行 60007 上限校验；审核仍使用 task_year 行锁保证并发重算一致。
>
> 迁移历史任务时，其草稿、待审核等在途填报必须逐笔终止并记录“任务层级与命名体系调整”原因和审计轨迹，不得自动审核通过；终止记录不再进入待办、审核或提醒。历史任务的填报、审核、材料和审计查询仍按原数据范围开放。
>
> 预算支出与佐证：`expenseAmount` 可空；零支出免佐证，支出 > 0 提交时必须至少 1 份预算佐证（60002），上传用 `bizType=BUDGET_ATTACHMENT`、引用类型 `SUBMISSION_BUDGET`，不计入 `minFileCount`。指标已设总预算时，累计已花（校审认定）+ 本次支出 > 总预算返回 `422 + 60008`，提交与校审通过时各校验一次，院审不校验超支；未设预算不限制。
>
> 认定支出核减：`approvedExpenseAmount` 仅 APPROVED 可选，不传默认继承——院审继承填报 `expenseAmount`，校审继承院审认定值；不能大于本级上限（院审 = 填报支出，校审 = 院审认定值），违反 60005；填报未填支出不能传。只有校审 APPROVED 的认定支出计入已花预算。填报列表与详情返回 `expenseAmount` / `approvedExpenseAmount`，详情另返回 `budgetFiles`；待审视图返回 `expenseAmount` / `approvedExpenseAmount`，历史审核视图返回 `expenseAmount` / `budgetFileIds`。

### 15.6 指标调整（M6）

| 方法 | 路径 | 说明 | 权限 |
| --- | --- | --- | --- |
| POST | `/adjustments/preview` | 试算非历史任务调整前后的数据和守恒校验（不保存）；转移接收单元须启用且可承接新 B，历史任务禁止 | `adjustment:apply` |
| POST ⚡ | `/adjustments` | 对非历史 B 发起调整；接收单元资格与分解预览、保存、下发使用同一校验，历史冻结目标不可调整 | `adjustment:apply` |
| GET | `/adjustments` | 申请列表；`scope=MINE` 我发起的 / `TODO` 待我处理 / `ALL` 全部；`TODO` 排除历史及已终止记录 | 按数据范围 |
| GET | `/adjustments/{adjustmentId}` | 详情（含审批环节、调整前后快照）；历史记录只读 | 按数据范围 |
| POST ⚡ | `/adjustments/{adjustmentId}/decision` | 当前环节处理非历史申请：`{ decision, comment, version }`；历史或迁移已终止申请禁止处理，审批链不增加 S 节点 | `adjustment:decide` |
| POST ⚡ | `/adjustments/{adjustmentId}/withdraw` | 申请人撤回非历史申请（生效前才可以）；历史或已终止申请禁止 | 申请人 |
| GET | `/tasks/{taskId}/adjustments` | 某 B 任务的调整历史时间线；历史任务记录仍可读 | 按数据范围 |

> 迁移历史任务时，其在途调整必须逐笔终止，记录体系调整原因、前后快照和审计轨迹，释放未生效冻结额度，不得自动使调整生效。终止后的申请只读，不再进入待办或提醒。

### 15.7 里程碑（M7）

| 方法 | 路径 | 说明 | 权限 |
| --- | --- | --- | --- |
| GET | `/milestones` | 按 `indicatorId` 或 `taskId` 查询；历史任务里程碑只读 | 按数据范围 |
| POST | `/milestones` | 为可量化 A、A+ 或非历史 B 新建里程碑；不可量化 A 和历史任务禁止 | `indicator:edit` / `submission:submit` |
| PATCH / DELETE | `/milestones/{milestoneId}` | 修改 / 删除非历史对象里程碑；不可量化 A 和历史任务禁止 | 同上 |
| GET | `/tasks/{taskId}/makeups` | 补做记录；历史任务既有记录只读 | 按数据范围 |
| POST ⚡ | `/makeups/{makeupId}/complete` | 非历史任务补做完成（PENDING → DONE，来源年度 MAKEUP_PENDING → MADE_UP；带 `version`）；历史任务禁止 | `submission:submit`（本单元） |

> 年度核算、补做生成及其他年度批处理必须跳过历史任务；不得为历史任务生成补做、待办或提醒。历史任务的全部写守卫由服务端执行，不能依赖前端隐藏按钮。

> 说明（阶段 5 补录）：`POST /makeups/{makeupId}/complete` 为新增行——PRD FR-M7-03 要求补做完成后标记“已补做”，原表只有查询入口；记录的生成入口在 M8 年度核算。删除里程碑的 `version` 经查询参数传递。

### 15.8 统计核算（M8）、大屏（M9）与导出

| 方法 | 路径 | 说明 | 权限 |
| --- | --- | --- | --- |
| GET | `/plans/{planId}/stats/overview?year=` | 总体概览；不含 S/方向维度，不可量化 A 不参与完成率 | 已登录（按数据范围） |
| GET | `/plans/{planId}/stats/by-unit?year=` | 按执行单元统计 | 同上 |
| GET | `/plans/{planId}/stats/by-indicator?year=` | 按可量化 A 级指标统计，返回 `IndicatorStat[]`；不提供 S/方向筛选或图表数据 | 同上 |
| GET | `/plans/{planId}/stats/tree?year=` | 可量化指标按 A → A+ → B 逐级下钻；节点不返回 `directionId`，B 叶节点返回 `level=B` 和 `isHistorical`；不接受方向参数、不返回 S 层 | 同上 |
| GET | `/indicators/{indicatorId}/trend` | 可量化指标各年度目标和实际的趋势；不可量化 A 无趋势数据；RATIO 年度含 `actualNumerator/actualDenominator` | 同上 |
| GET | `/plans/{planId}/gantt?indicatorId=` | 全计划或单 A 的 A→B 全年度甘特读模型，含进度、里程碑、FS 依赖和关键路径；按数据范围裁剪并归集历史 A+ | 已登录（按数据范围） |
| POST ⚡ | `/plans/{planId}/task-dependencies` | 创建同计划 B 的 FS 依赖；拒绝自依赖、重复、跨计划、历史任务和成环 | `allocation:edit` |
| DELETE | `/task-dependencies/{dependencyId}?version=` | 逻辑删除依赖，必须携带当前版本 | `allocation:edit`（按数据范围） |
| POST ⚡ | `/plans/{planId}/years/{year}/settle` | 历史兼容接口，不在新计划概览提供入口；年度核算并锁定，跳过历史任务的批处理写入和补做生成，历史已审核值仍保留用于历史统计 | `settlement:manage` |
| GET | `/plans/{planId}/years/{year}/settlement` | 历史年度核算结果查询（含逐任务明细与待补做关联；未核算时 items 为空） | 已登录（按数据范围） |
| POST ⚡ | `/plans/{planId}/years/{year}/unlock` | 历史兼容接口，不在新计划概览提供入口；解锁年度数据必须带 `reason` | `settlement:manage` |
| POST ⚡ | `/plans/{planId}/final-settle` | 历史兼容接口，不在新计划概览提供入口；不可量化 A 不参与，历史任务不生成新的核算写入 | `settlement:manage` |
| GET | `/plans/{planId}/final-settlement` | 历史五年核算结果查询（未核算返回 10003） | 已登录 |
| GET | `/screens/{planId}?year=` | 大屏聚合数据（可缓存 1–5 分钟）；A 级指标面板字段为 `byIndicator: IndicatorStat[]`，并提供 A → A+ → B 下钻，不含 S、方向筛选或方向下钻 | `screen:view` |
| POST ⚡ | `/exports` | 创建异步导出任务：`{ type: ExportType, params }`，返回 `exportId` | 视导出类型而定 |
| GET | `/exports/{exportId}` | 查询导出任务状态；成功时返回签名下载地址 | 任务创建人 |

材料 ZIP 导出约定（任务 3 补录）：`POST /exports` 使用 `{ type: "MATERIAL_ZIP", params: { fileIds: string[] } }`，必须携带 `Idempotency-Key`，权限为 `material:view` 且逐文件套用材料库数据范围。`fileIds` 至少 1 项，服务端自动去重；仅允许导出材料库可见的审核通过填报材料及有权访问的指标材料，文件不存在返回 80004，越权或材料不符合材料库可见条件返回 20005。任务创建时固定文件 ID，异步生成 ZIP；执行期间文件或物理内容已删除时任务置为 `FAILED`，`errorMessage` 明确指出缺失文件。ZIP 以 `建设方向/指标编号/材料名` 组织文件，同目录重名自动追加稳定序号，并附 `manifest.csv`（材料名、ZIP 路径、指标、任务、学院、审核通过时间）；路径分隔符和非法文件名字符会被清理。创建和下载分别沿用 `EXPORT`、`FILE_DOWNLOAD` 审计，导出任务及签名地址仅创建人可查询。

统计报表查看约定（2026-11-04 调整）：`stats:view` 授予 ADMIN / LEADER / SCHOOL_OWNER / UNIT_OWNER，统计报表对所有拥有 `stats:view` 的角色开放，不设下发步骤，也不存在报表下发配置接口与 `stats:distribute` 权限。纯学院角色（UNIT_OWNER 且没有全校或建设方向负责人数据范围）直接访问 overview、tree、by-unit、by-indicator、trend，年度、五年累计和趋势只归集本单元 B，趋势不得读取全校完成值缓存；多角色按数据范围并集访问。大屏和异步 Excel 的内部统计行为不受影响。

甘特图 `data` 固定包含 `plan/years/nodes/milestones/dependencies/criticalPath/graph`。节点以 `kind=indicator/task` 和 `parentId` 组成 A→B，`years[]` 包含目标、审核完成值、完成率、状态和版本；里程碑保留真实 `dueDate/relatedYear`。`criticalPath.status` 为 `EMPTY/OK/NO_DEPENDENCIES/UNSCHEDULED/CYCLE_DETECTED/YEAR_CONFLICT`，关键任务和边以字符串 ID 数组返回。依赖请求体为 `{ predecessorTaskId, successorTaskId, type: "FS" }`；创建必须携带 `Idempotency-Key`。依赖只表达计划关系，不自动修改目标或阻塞填报。

`GET /plans/{planId}/stats/by-indicator?year=` 的统一响应 `data` 为 `IndicatorStat[]`，无数据时返回 `[]`。`GET /screens/{planId}?year=` 的 `byIndicator` 使用同一数组项结构，不保留方向维度字段。

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| `indicatorId` | string | 可量化 A 的指标 ID |
| `code` | string | A 指标编号 |
| `name` | string | A 指标名称 |
| `aPlusCount` | integer | 该 A 下的 A+ 数量 |
| `taskCount` | integer | 当前可执行的非历史 B 数量，历史任务不计入 |
| `achievedCount` | integer | 上述当前任务中的已达标数量 |
| `completionRate` | number / null | 所选年度完成率，小数传输；无有效计算基数时为 `null` |
| `cumulativeRate` | number / null | 五年累计完成率，小数传输；无有效计算基数时为 `null` |

> 所有 Excel 导出**统一走异步导出任务**，避免大数据量时请求超时。

> 说明（规范符合性补录 2026-10-24）：
> - `GET /screens/{planId}` 响应新增 `coreNumbers = { indicatorACount, indicatorAPlusCount, taskCount, materialCount, approvedThisYearCount }`（界面设计规范 9.1④ 核心数字条；materialCount = 该计划填报记录下挂的佐证材料文件数）；`adjustmentStats` 新增 `postponeCount` / `transferCount`（`POSTPONE_TRANSFER` 双重计入两个分项）。均为新增字段，旧客户端不受影响。
> - `GET /plans/{planId}/stats/tree` 仅接受计划、年度及通用分页/数据范围参数，树固定为 A → A+ → B；节点不含 `directionId`，B 叶子使用 `level=B` 并返回 `isHistorical`；不提供 S/方向参数或方向下钻。
> - `GET /tasks` 列表项与 `GET /tasks/{taskId}` 详情新增 `deadline`（YYYY-MM-DD，填报截止日 = 展示年度 + 系统参数 `plan.fillDeadline`，默认 12-31；无展示年度为 null）；`GET /todos` 的 `items[]` 新增 `deadline`（仅 FILL / REVIEW 有值）。新增系统参数 `plan.fillDeadline`（V6 迁移，默认 `12-31`，界面设计规范 A8）。
>
> 说明（五年累计进度补录 2026-10-25）：年度目标是过程刻度，五年总量目标才是 100%（如「五年 5 本教材」不必每年 1 本）。运行期新增五年累计口径字段，取值规则与五年核算一致（INCREMENT 各年完成值之和；STOCK/GROWTH 最新有数据年总量；RATIO/DIRECT_PERCENT 最新有数据年比率；BOOLEAN 任一年完成为 1），完成率 = 累计完成 ÷ 五年总量目标：
> - `GET /plans/{planId}/stats/overview` 新增 `cumulativeCompletionRate`（可见可量化 A 指标累计完成率的算术平均，按数据范围过滤，不可量化 A、无有效五年目标及未下发 AUTO_SUM 指标不进入分母；纳入统计但未产生完成值的指标按 0 计入）；
> - `GET /plans/{planId}/stats/tree` 节点（A / A+ / B）新增 `cumulativeActual` / `cumulativeRate`；节点同时返回 `actualTotal`（STOCK / GROWTH 年度完成总量，GROWTH 的 `actualValue` 为增长率，展示完成量时使用 `actualTotal`）；
> - `GET /plans/{planId}/stats/by-unit` 与 `by-indicator` 新增 `cumulativeRate`：by-unit 对有效 B 任务累计完成率求平均，未产生完成值按 0 计入；by-indicator 先按 A 归集全部可见 B 的完成值再除以 A 五年目标，RATIO 必须按 Σ分子 ÷ Σ分母归集，禁止平均 B 完成率。五年累计使用全规划期数据，不受所选年度目标是否为 0 影响；
> - `GET /indicators/{indicatorId}/trend` 新增 `cumulativeActual` / `cumulativeRate`（MANUAL 汇总的 A 优先取人工认定值）；
> - `GET /tasks` 列表项与 `GET /tasks/{taskId}` 详情新增 `cumulativeActual` / `cumulativeRate`。
> - `GET /tasks` 列表项新增 `yearTargets`（全规划期年度目标数组），供指标总表展开 B 后直接展示全部年度，避免逐任务查询详情。
> - 调整申请任务勾选补录（2026-11-04）：`GET /tasks` 新增 `planId` 过滤参数；列表项新增 `adjustableAmount`，INCREMENT 按展示年度的目标 − 已认定 − 已冻结计算，其他口径返回 null，供调整前识别剩余可调整量。
> - `GET /reviews/pending` 新增 `keyword`、`submittedAtFrom`、`submittedAtTo` 查询参数；关键字匹配任务编号、指标编号或名称，时间采用 ISO 8601。
> - `POST /plans` 的 COPY 请求使用 `copyAllocations` 选择是否复制 B 分工结构；复制后的任务与年度均为待下发/未激活状态，不复制接收、填报、审核或调整执行数据。
> 均为新增字段，旧客户端不受影响。
>
> 统计统一口径：不可量化 A 不进入统计树、A 级完成率或完成率分母，也不计入大屏核心数字的 A / A+ 数量；历史任务的已审核完成值继续在历史统计及相应完成值汇总中保留，不得简单过滤删除。当前待办、预警、提醒和可执行数量（含 `coreNumbers.taskCount`）必须排除历史任务，年度批处理不得为其生成新记录。统计、大屏和普通业务导出均不包含 S/方向维度。

### 15.9 日志（M10）、待办和通知（M11）

| 方法 | 路径 | 说明 | 权限 |
| --- | --- | --- | --- |
| GET | `/audit-logs` | 查询日志（时间范围、单元、指标、动作、操作人） | `audit-log:view` |
| GET | `/todos` | 我的待办：待填报、待审核、待审批；不再生成待确认接收；可选 `planId/year` 过滤，items 与 summary 同口径；列表和计数均排除历史任务及迁移已终止记录 | 已登录 |
| GET | `/notifications` | 站内消息 | 已登录 |
| POST | `/notifications/{notificationId}/read` | 标记已读 | 已登录 |
| POST | `/notifications/read-all` | 全部标记为已读 | 已登录 |

> 说明（阶段 7 补录）：
> - `GET /todos` 不分页，响应 `{ items, summary }`：`items[] = { type, bizId, planId, year, bizCode, detail, todoSince, deadline }`，`type ∈ { FILL 待填报, REVIEW 待审核, ACCEPT 待确认接收, APPROVAL 待审批 }`；`bizId` 语义：FILL / ACCEPT = B 任务 id，REVIEW = 填报 id，APPROVAL = 调整申请 id；`summary` 为各类型计数。聚合口径：FILL = 本单元非历史任务进行中 / 待补做 / 年度已激活未惰性激活的任务年度；REVIEW 与 `/reviews/pending` 同口径；ACCEPT = 本单元已下发未确认接收的非历史任务；APPROVAL = 非历史且未终止调整申请当前环节的期望处理人。所有类型和 `summary` 数量均排除历史任务、迁移已终止记录，不得再为其生成提醒。
> - `GET /todos` 的 `items[]` 新增 `planId/year`，用于计划隔离与对象深链；`bizId` 语义不变。FILL 链接携带任务年度，REVIEW 携带 `submissionId`，ACCEPT 携带 `taskId/year`，APPROVAL 携带 `adjustmentId`。
> - `GET /notifications` 分页响应在标准结构上增加 `unreadCount`（未读总数，用于角标）；`unreadOnly=true` 只查未读；`type` 按 NotificationType 过滤。`read` / `read-all` 仅本人消息，无需幂等键（天然幂等）；`read-all` 返回 `{ readCount }`。
> - `GET /audit-logs` 过滤参数：`occurredAtFrom` / `occurredAtTo`（ISO 8601，两端都包含）、`unitId`、`action`（英文逗号多值）、`operatorId`、`resourceType`、`resourceId`；默认 `occurredAt` 倒序。审计日志导出走统一异步导出（`POST /exports`，`type=AUDIT_LOGS`，权限 `audit-log:export`，`params` 与查询同形、无需 planId，见 16.6）。

### 15.10 系统管理（M12）与文件

LEADER 持有 `system:manage` 时，PC 只显示“执行单元、组织架构、主要建设方向、专业群、用户与角色”五个页签；角色权限设置、字典、参数配置、飞书集成和双高管理平台机器人页签仅 ADMIN 显示。多角色包含 ADMIN 时显示全部页签。LEADER 的“用户与角色”为全校人员只读目录；UNIT_OWNER 的独立“用户管理”复用同一目录，归属本学院任意负责人的纯 STAFF 及本人创建且同学院的 UNIT_OWNER 可写。`GET /users` 允许 `system:manage` 或 `user:create`，支持姓名/工号关键字、单元、角色、启停状态和分页；该人员目录不改变任务、指标和填报的业务数据范围。调用人具有 UNIT_OWNER 且不同时具有 ADMIN/LEADER 时，目录仅返回 UNIT_OWNER/STAFF 人员，指定其他角色筛选直接返回空页，多角色人员的返回角色标签同步过滤为这两类。非 ADMIN 调用 `GET /users` 和 `GET /users/options` 时，服务端强制过滤 `directory_visible=false` 的目录隐藏账号，任何筛选参数均不能绕过；ADMIN 不附加该条件。隐藏仅影响人员目录和人员选项，不影响账号密码/飞书登录、令牌刷新、角色权限和历史业务引用。通用用户修改、删除、角色设置和密码重置仅 ADMIN 可执行，并在服务层再次校验角色。独立“用户添加”继续按 `user:create` 和原分级矩阵执行；`/users/staff` 写接口用于可管理账号（归属本学院任意负责人的纯 STAFF、本人创建且同学院的 UNIT_OWNER）的资料、启停、密码、删除及角色互转，并按 manageable 在独立用户管理页面行级展示。

| 方法 | 路径 | 说明 | 权限 |
| --- | --- | --- | --- |
| GET / POST | `/plans/{planId}/directions` | 系统管理“主要建设方向”面板的列表 / 新增；列表和详情 DTO 同时返回 `leaderId` 与 `leader`（UserRef / null），新增时传 `leaderId` | `system:manage`（ADMIN / LEADER） |
| PATCH / DELETE | `/directions/{directionId}` | 修改 S 名称、排序、`leaderId` / 删除 S；负责人须具有 LEADER 角色；关联指标已下发后仅可更换总负责人 | `system:manage`（ADMIN / LEADER） |
| PUT | `/indicators/{indicatorId}/direction` | 设置未下发 A 的 S 归属 `{ directionId, version }`；归属变化时按新方向自动生成 A01、B01…等编码，未分配方向暂用 A 系列；自身或下属已下发后禁止，历史 A+ 仅同步归属、不改编码 | `system:manage`（ADMIN / LEADER） |
| GET / POST | `/org-units` | 执行单元列表 / 新增；资源包含 `isEnabled`、`isBAssignable`。V17 将现有单元统一迁移为 `01`、`02`…；新增无需传编码，服务端按包含软删除记录在内的纯数字编码最大值 +1 生成；V21 将新 A→B 任务编号统一为当前指标编码 + 数字单元编码，历史 A+ 任务编号保持不变 | 已登录 / `system:manage` |
| PATCH | `/org-units/{unitId}` | 修改、停用或配置“可承接新 B”（`isBAssignable`）；既有历史任务不受影响 | `system:manage` |
| GET / POST | `/major-groups` | 专业群列表 / 新增 | 已登录 / `system:manage` |
| PATCH | `/major-groups/{majorGroupId}` | 修改专业群 | `system:manage` |
| GET | `/users` | 全校人员目录，支持 unitId / role / keyword / isEnabled / 分页；手机号脱敏，不改变其他业务数据范围。非 ADMIN 强制排除 directory_visible=false；UNIT_OWNER 且非 ADMIN/LEADER 时仅返回 UNIT_OWNER/STAFF，其他角色筛选返回空页，展示角色标签同步过滤。每项返回 createdBy / manageable，后者在纯 STAFF 归属本学院任意负责人（当前 UNIT_OWNER 的 unitIds 与目标 user_unit 有交集）或 UNIT_OWNER 为本人创建且同学院时为 true | `system:manage` 或 `user:create` |
| POST | `/users` | 分级新增用户。创建矩阵：ADMIN → ADMIN/LEADER/SCHOOL_OWNER/UNIT_OWNER/STAFF；LEADER → LEADER/SCHOOL_OWNER/UNIT_OWNER；SCHOOL_OWNER → SCHOOL_OWNER/UNIT_OWNER；UNIT_OWNER → STAFF（2026-11-27 起学院负责人仅可创建干事，不能创建学院负责人）。创建 STAFF 时请求角色只能为 STAFF，单元字段必须留空。UNIT_OWNER 创建时无需传 `ownerUserId`，服务端归属当前创建人并继承其全部学院；ADMIN（含 ADMIN+UNIT_OWNER）创建时必须传 `ownerUserId`，候选人须未删除、启用、含 UNIT_OWNER 且 user_unit 非空，服务端归属所选负责人并继承其全部学院，createdBy 仍记录实际 ADMIN。其他场景误传 `ownerUserId` 或伪造单元均返回 10001。创建 UNIT_OWNER 时若创建人含 UNIT_OWNER，目标单元必须非空且为本人单元子集。新干事不生成任务分配 | `user:create` |
| GET | `/users/import-template` | 下载用户 Excel 导入模板；含填写说明、当前可创建角色及动态单元字典，输入列为文本格式，记录 FILE_DOWNLOAD 审计。ADMIN 模板不列 STAFF，并提示通过单个添加页选择归属负责人 | `user:create` |
| POST | `/users/import-preview` | multipart `file` 上传 `.xlsx≤10MB`，最多 200 个非空数据行；返回 `{ importId, totalRows, validRows, invalidRows, rows[] }`，逐行含 rowNum、六个字段、valid、errors，手机号脱敏。ADMIN 的 STAFF 行返回逐行错误，须改用单个添加页；UNIT_OWNER 导入干事规则不变。预览批次绑定创建人并暂存 30 分钟，不保存密码 | `user:create` |
| POST ⚡ | `/users/import-confirm` | 请求 `{ importId, initialPassword }`，统一初始密码 8–64 位；预检有错返回 `10001`，跨创建人返回 `20005`，批次不存在或过期返回 `10003`。确认重新校验权限、角色、学院及工号，并再次拒绝 ADMIN 批次中的 STAFF，整批成功或回滚，返回 `{ createdCount, userIds }`，IMPORT 审计不记录密码 | `user:create` |
| GET | `/users/staff` | UNIT_OWNER 查询本学院纯 STAFF 账号（含其他创建人），支持 unitId / keyword / isEnabled / 分页；多角色、外院及无学院关系账号排除；createdBy / manageable 用于标识可管理行，归属本学院任意负责人的纯 STAFF 不限创建人均可管理 | `user:create` + UNIT_OWNER |
| PATCH | `/users/staff/{userId}` | 编辑归属本学院任意负责人的纯 STAFF 及本人创建且同学院的 UNIT_OWNER，支持 name / phone / unitId / isEnabled / role，必须带 version；unitId 仅限负责人当前学院并保留范围外关系。role 变化时必须填写 1–500 字 reason，资料与角色在同一事务保存并复用互转阻断；未变角色时不改 owner_user_id，他人创建的 UNIT_OWNER、多角色或外院返回 20005，停用吊销 refreshToken | `user:create` + UNIT_OWNER |
| POST | `/users/staff/{userId}/password-reset` | 重置归属本学院任意负责人的纯 STAFF 及本人创建且同学院的 UNIT_OWNER 密码，必须带 password / version，清除登录锁定并吊销全部 refreshToken；越权返回 20005 | `user:create` + UNIT_OWNER |
| PUT | `/users/staff/{userId}/roles` | 可管理账号（归属本学院任意负责人的纯 STAFF、本人创建且同学院的 UNIT_OWNER）的 UNIT_OWNER / STAFF 单角色互转，必须带 version + reason；非 ADMIN 负责人仅可将 UNIT_OWNER 转为 STAFF，将干事提升为负责人返回 20004；转 STAFF 时其未归档培训采集表自动移交同单元的操作负责人（updateById 推进 version），操作人不在该单元时保留阻断；其余有效负责人引用、任务或培训分配、下属干事、草稿/待审填报及在途调整返回 40008；转 STAFF 写 owner_user_id=当前负责人，转 UNIT_OWNER 清空，createdBy 和历史不变，成功吊销 refreshToken | `user:create` + UNIT_OWNER |
| DELETE | `/users/staff/{userId}` | 逻辑删除归属本学院任意负责人的纯 STAFF 及本人创建且同学院的 UNIT_OWNER，必须带 version + reason；阻断、关系清理和审计规则与 ADMIN 删除一致，他人创建的 UNIT_OWNER、多角色或外院返回 20005 | `user:create` + UNIT_OWNER |
| GET | `/users/options` | 用户选项（负责人选择等轻量场景，返回启用用户的 id/name/username）；非 ADMIN 强制排除 directory_visible=false，ADMIN 可查看全部启用用户 | 已登录 |
| GET | `/users/login-locks` | 查询连续登录失败次数大于 0 或仍在锁定中的未删除账号，返回 `userId / username / name / loginFailCount / lockedUntil / isEnabled / locked`；对应系统管理 ADMIN 专属“登录锁定”页签 | `system:manage`（仅 ADMIN，服务层复核） |
| POST | `/users/login-locks/clear` | 清零全部未删除账号的 `login_fail_count` 并清除 `locked_until`，返回 `{ clearedCount }`；写入 `UNLOCK` 审计（resourceType=user，resourceId=login-locks） | `system:manage`（仅 ADMIN，服务层复核） |
| PATCH | `/users/{userId}` | 修改或停用用户 | `system:manage`（仅 ADMIN，服务层复核） |
| DELETE | `/users/{userId}` | 逻辑删除用户，请求体 `{ version, reason }`；禁止删除本人和最后一名启用 ADMIN，有效负责人引用、未删除下属干事、草稿/待审填报及在途调整须先处理。清理当前角色、学院、任务分配并吊销 refreshToken，保留历史业务字段及姓名 | `system:manage`（仅 ADMIN，服务层复核） |
| PUT | `/users/{userId}/roles` | 设置用户角色（必须带 `reason`） | `system:manage`（仅 ADMIN，服务层复核） |
| GET | `/role-permissions` | 查询四类固定角色的功能权限矩阵、权限目录和各角色 `version`；`configurableRoles` 为可配置组合，`lockedRoles` 为锁定组合 | `system:manage`（ADMIN / LEADER） |
| PUT | `/role-permissions/{role}` | 整体设置指定角色的功能权限 `{ permissions, reason, version }`；核心权限不可移除、未开放组合不可授予，冲突返回 `10005`，前后快照写入 `PERMISSION_CHANGE` 审计 | `system:manage`（ADMIN / LEADER） |
| POST | `/users/{userId}/password-reset` | 重置用户密码（重置后吊销该用户全部 refreshToken） | `system:manage`（仅 ADMIN，服务层复核） |
| GET | `/dicts/enums` | 全部枚举的中文名称 | 已登录 |
| GET / PUT | `/dicts/{dictType}` | 字典（计量单位等） | 已登录 / `system:manage` |
| GET / PATCH | `/settings` | 系统参数；消息推送与机器人调度分别通过 `feishu.pushEnabled`、`feishu.botEnabled` 修改，必须携带各项当前 version，冲突返回 10005 | `system:manage` |
| POST | `/files` | 直接上传 | 已登录 |
| POST | `/files/multipart/init` | 初始化分片上传 | 已登录 |
| PUT | `/files/multipart/{uploadId}/parts/{partNumber}` | LOCAL 上传分片 | 上传人 |
| GET | `/files/multipart/{uploadId}/parts/{partNumber}/upload-url` | MINIO 分片预签名直传地址 | 上传人 |
| GET | `/files/multipart/{uploadId}` | 查询已上传的分片 | 上传人 |
| POST | `/files/multipart/{uploadId}/complete` | 完成分片上传 | 上传人 |
| GET | `/files/{fileId}` | 文件信息 | 按业务权限 |
| GET | `/files/{fileId}/preview` | 获取预览地址 | 按业务权限 |
| GET | `/files/{fileId}/download-url` | 获取下载地址 | 按业务权限 |

> 用户导入模板字段为 `姓名、工号、手机号、角色编码、主单元编码、其他单元编码`；多角色和多单元支持中英文逗号，STAFF 单元列必须留空。统一密码只在确认请求传输，不进入 Excel、预览、暂存批次、响应或审计。用户导入是 5.8 默认逐条处理的明确例外：任一预检错误禁止确认，确认阶段任一创建失败整批回滚，不静默跳过、不覆盖已有账号。已逻辑删除同工号允许创建全新 ID。

### 15.11 集成（M13）

| 方法 | 路径 | 说明 | 鉴权方式 |
| --- | --- | --- | --- |
| POST | `/integrations/feishu/events` | 飞书事件回调 | 飞书签名 |
| POST | `/integrations/feishu/card-actions` | 飞书卡片交互回调（P1） | 飞书签名 |
| GET | `/integrations/feishu/status` | 飞书集成状态（配置概览 + 最近一次同步结果，P15 飞书集成 Tab） | `system:manage` |
| POST ⚡ | `/integrations/feishu/sync-org` | 手动同步组织架构（P1） | `system:manage` |
| GET | `/integrations/feishu/bot/status` | 双高管理平台机器人连接、开关、cron、规则及今日推送统计，不返回秘密 | `system:manage` |
| GET | `/integrations/feishu/bot/logs` | 机器人推送记录；支持状态、通知类型、关键字、创建日期及标准分页；仅返回 `feishu.logClearedAt` 清空时点之后创建的记录，清空不删除站内通知，后续新日志正常显示 | `system:manage` |
| POST ⚡ | `/integrations/feishu/bot/run` | 手动执行 `{ job: PROGRESS / LEADER_DIGEST }`，返回扫描、新增和去重数量；写 UPDATE 审计 | `system:manage` |

### 15.12 职业培训信息采集（TRAINING）

| 方法 | 路径 | 说明 | 权限 |
| --- | --- | --- | --- |
| POST ⚡ | `/training-plans` | 创建 DRAFT 培训计划及采集表 `{ name, startYear, endYear, baselineYear, unitId, ownerId }`；同名有效 TRAINING 计划重复调用返回已有采集表，不生成指标、任务或 plan_year | `system:manage` |
| GET | `/training-sheets` | 当前用户可读取的采集表，支持 planId 过滤；指定 UNIT_OWNER 仅限本人负责表，纯 STAFF 仅返回本人已分配表，LEADER 全校读取以支持计划卡和审核详情；sheet 含 canAssignStaff | ADMIN、LEADER + `submission:review`、指定负责人或已分配纯 STAFF + `training:fill` |
| GET | `/training-reviews/pending` | 分页返回当前用户实际可处理的培训待审，支持 planId、unitId、reviewNode；院审排除本人提交 | `submission:review` + 当前节点数据范围 |
| GET | `/training-sheets/{sheetId}` | 返回 `{ sheet, fields, projects, reviews }`；sheet 为项目状态汇总，projects 逐项含 status、submitterRole、currentReviewNode、revisionNo、canEdit、canReview、reviewComment、files，reviews 含 projectId/rowNo | `training:fill` 或 `submission:review`，逐 ID 校验范围；STAFF 须已分配 |
| GET | `/training-sheets/{sheetId}/staff` | 返回 `{ version, staff, assignableStaff, canAssignStaff }`；候选人限采集表单元内启用纯 STAFF | ADMIN 或指定负责人 + `training:fill` |
| PUT | `/training-sheets/{sheetId}/staff` | 整体保存 `{ version, staffIds[] }` 并返回最新分配视图；支持多人及部分或全部移除，实际变化推进 version，归档返回 30002，移除后干事立即失去培训和附件访问权限 | ADMIN 或指定负责人 + `training:fill` |
| PUT | `/training-sheets/{sheetId}/projects` | 整体保存 `{ version, projects[] }`，每个项目含 `{ id?, rowNo, data, fileIds[] }`；草稿允许缺项，仅 DRAFT/REJECTED 项目可写，待审和已通过项目的数据及附件均不能修改或删除；新项目保存后绑定附件，实际变化推进 version | 指定负责人或已分配纯 STAFF + `training:fill` |
| POST ⚡ | `/training-sheets/{sheetId}/submit` | 提交 `{ version, projectIds[] }`，至少选择一个完整且可编辑项目；仅选中项目进入审核，其他草稿继续编辑。纯 STAFF 进入 UNIT_REVIEW，UNIT_OWNER/管理员代填进入 LEADER_REVIEW，各项目 revisionNo+1 | 指定负责人或已分配纯 STAFF + `training:fill` |
| POST ⚡ | `/training-sheets/{sheetId}/review` | 审核 `{ projectId,version,result,comment?,reason? }`；院审通过仅将该项目转校审，校审通过项目为 APPROVED 且 plan 置 ACTIVE；任一级驳回该项目为 REJECTED，意见必填（60004） | 同学院 UNIT_OWNER 院审、LEADER 校审、ADMIN 按节点代审 + `submission:review` |
| GET | `/training-sheets/{sheetId}/export` | 按原模板导出 57 列、四行复合表头，从第 5 行写项目；后端仅导出 APPROVED 项目，无已通过项目返回 60001，记录导出和下载审计 | `training:fill` 或 `submission:review`，逐 ID 校验范围 |

> 项目状态为 DRAFT / PENDING_REVIEW / APPROVED / REJECTED，待审节点为 UNIT_REVIEW / LEADER_REVIEW。PENDING_REVIEW 和 APPROVED 项目只读，REJECTED 项目可修改重提并重新走完整审核链；未选中或其他状态项目不受本次提交影响。sheet.status 仅为汇总：任一项目待审为 PENDING_REVIEW，非空且全部通过为 APPROVED，无待审且存在驳回为 REJECTED，其他为 DRAFT；待审项目节点不一致时 sheet.currentReviewNode=null。培训审核记录关联 projectId 并写入只追加 training_review，不写普通 submission。项目数据使用 c01–c57 稳定键，`c14=c32=Σ(c18:c31)`、`c44=Σ(c33:c43)`、`c54=Σ(c45:c53)`，合计及到账经费由后端 BigDecimal 重算，填报人取当前用户。保存、分配、提交和审核带 version，创建、提交和审核必须幂等；越权返回 20005，版本冲突返回 10005。附件使用 FileBizType=TRAINING_ATTACHMENT、file_ref.biz_type=TRAINING_PROJECT，随草稿 TEMP→BOUND，移除引用后退 TEMP；审核人员按培训读范围预览下载，57 列 Excel 不增加附件列。未分配纯 STAFF 的 `/auth/me` 不返回 training:fill，直接访问仍由服务端逐表拒绝。TRAINING 不进入指标计划或年度核算流程。

> 客户端计划上下文必须隔离：PC/H5 的 `metrics:current-plan` 只允许保存显式 `planType=INDICATOR` 的 `{ id, name, planType }`；TRAINING 不得写入，尝试写入时清除旧缓存，缺少 `planType` 的历史缓存按无效处理。材料库、统计报表、大屏、主要建设方向、指标总表、分解下发、调整申请、学院工作台和模板的计划候选及默认回退必须排除 TRAINING；直接以 TRAINING planId 打开计划概览时，PC 回到通用 INDICATOR 概览入口，H5 回到计划首页。培训页面只调用本节接口，不得在页面切换后把 TRAINING planId 传给指标、任务、普通填报、统计或年度核算接口。计划首页和统一审核中心可按既有培训业务规则保留培训计划。

---

## 16. 示例

### 16.1 飞书免登

```http
POST /api/v1/auth/feishu/login
Content-Type: application/json
X-Client-Type: FEISHU_MOBILE

{ "code": "f2a9c7e1b3d4" }
```

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "accessToken": "eyJhbGciOi...",
    "accessTokenExpiresAt": "2026-10-22T18:10:00+08:00",
    "refreshToken": "rt_7b1d...",
    "refreshTokenExpiresAt": "2026-10-29T16:10:00+08:00",
    "user": {
      "id": "1849000000000000201",
      "name": "张三",
      "unit": { "id": "1849000000000000303", "code": "C03", "name": "数字影视传媒产业学院" },
      "roles": ["UNIT_OWNER"]
    }
  },
  "requestId": "0b6e8a52-31f4-4c7e-a1f9-5d2c7b8e9a10"
}
```

### 16.2 新增 A+ 指标

```http
POST /api/v1/plans/1849000000000000001/indicators
Authorization: Bearer eyJhbGciOi...
```

```json
{
  "level": "A_PLUS",
  "parentId": "1849000000000000100",
  "name": "新增省级教学成果奖",
  "nature": "CONSTRAINT",
  "measureType": "NUMBER",
  "statCaliber": "INCREMENT",
  "unit": "项",
  "targetDirection": "HIGHER_BETTER",
  "description": "以省教育厅公布的获奖文件为准，按第一完成单位统计",
  "baselineValue": null,
  "totalTarget": 4,
  "yearTargets": [
    { "year": 2026, "target": 1 },
    { "year": 2027, "target": 1 },
    { "year": 2028, "target": 0 },
    { "year": 2029, "target": 1 },
    { "year": 2030, "target": 1 }
  ],
  "ownerId": null,
  "evidenceRequirement": "获奖文件、证书扫描件"
}
```

> `ownerId` 为 `null` 时沿用上级 A 的负责人；主体和 S 归属由服务端在后台沿用，请求及普通详情均不展示 S。上级 A 必须可量化。

### 16.3 保存分解矩阵（A+ → B）

```http
PUT /api/v1/indicators/1849000000000000101/allocation
```

```json
{
  "version": 5,
  "rows": [
    {
      "unitId": "1849000000000000301",
      "ownerId": "1849000000000000211",
      "yearTargets": [
        { "year": 2026, "target": 1 }, { "year": 2027, "target": 0 },
        { "year": 2028, "target": 0 }, { "year": 2029, "target": 0 }, { "year": 2030, "target": 0 }
      ]
    },
    {
      "unitId": "1849000000000000303",
      "ownerId": "1849000000000000201",
      "yearTargets": [
        { "year": 2026, "target": 0 }, { "year": 2027, "target": 1 },
        { "year": 2028, "target": 0 }, { "year": 2029, "target": 1 }, { "year": 2030, "target": 1 }
      ]
    }
  ]
}
```

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "indicatorId": "1849000000000000101",
    "version": 6,
    "isBalanced": true,
    "summary": [
      { "year": 2026, "indicatorTarget": 1, "allocatedTarget": 1, "diff": 0 },
      { "year": 2027, "indicatorTarget": 1, "allocatedTarget": 1, "diff": 0 },
      { "year": 2028, "indicatorTarget": 0, "allocatedTarget": 0, "diff": 0 },
      { "year": 2029, "indicatorTarget": 1, "allocatedTarget": 1, "diff": 0 },
      { "year": 2030, "indicatorTarget": 1, "allocatedTarget": 1, "diff": 0 }
    ]
  },
  "requestId": "..."
}
```

> 请求 `rows` 只能包含启用且可承接新 B 的单元及非历史任务。响应的 `allocatedTarget` 按“历史冻结目标 + 非历史 B 目标”计算；本例历史冻结基数为 0。数量型各年 `allocatedTarget ≥ indicatorTarget` 时 `isBalanced=true`，允许等于或超额；仅合计不足时 `isBalanced=false`，仍可保存非历史草稿，但下发返回 `50001`（见 6.3 示例）。历史目标不可通过本接口修改。

### 16.4 填报并提交（占比型）

假设 B 任务 `1849000000000000602` 是占比型（`RATIO`）指标，例如“双师型教师占比”：

```http
POST /api/v1/tasks/1849000000000000602/submissions
```

```json
{
  "year": 2026,
  "value": { "numerator": 62, "denominator": 100 },
  "remark": "截至 2026 年 10 月，本院专任教师 100 人，其中双师型 62 人",
  "fileIds": ["1849000000000000701", "1849000000000000702"]
}
```

返回的草稿 `id` 为 `1849000000000000801`，`version` 为 `1`。然后提交：

```http
POST /api/v1/submissions/1849000000000000801/submit
Idempotency-Key: 3f9a1c7e-6b2d-4e8f-9a0b-1c2d3e4f5a6b
```

```json
{ "version": 1 }
```

### 16.5 发起转移申请并审批

B 任务 `1849000000000000601`（`A01-2-C03`，增量累计型）把 2026 年的 1 项转给另一个学院，并在 2027 年完成：

```http
POST /api/v1/adjustments
Idempotency-Key: 8c2e4a6b-0d1f-4a3c-9e5b-7f6a8d9c0b1e
```

```json
{
  "type": "POSTPONE_TRANSFER",
  "taskId": "1849000000000000601",
  "toUnitId": "1849000000000000305",
  "items": [
    { "fromYear": 2026, "toYear": 2027, "amount": 1 }
  ],
  "reason": "本院 2026 年申报项目未获立项，经协商由游戏产业学院在 2027 年承接",
  "fileIds": []
}
```

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "id": "1849000000000000901",
    "status": "PENDING_OWNER_REVIEW",
    "currentNode": "OWNER_REVIEW",
    "version": 1,
    "snapshot": {
      "before": [
        { "taskCode": "A01-2-C03", "year": 2026, "target": 1 },
        { "taskCode": "A01-2-C05", "year": 2027, "target": 0 }
      ],
      "after": [
        { "taskCode": "A01-2-C03", "year": 2026, "target": 0 },
        { "taskCode": "A01-2-C05", "year": 2027, "target": 1 }
      ]
    }
  },
  "requestId": "..."
}
```

各环节的处理人调用同一个接口：

```http
POST /api/v1/adjustments/1849000000000000901/decision
Idempotency-Key: 1a2b3c4d-5e6f-4a7b-8c9d-0e1f2a3b4c5d
```

```json
{ "decision": "APPROVE", "comment": "同意", "version": 1 }
```

> 依次经过 `OWNER_REVIEW` → `RECEIVER_CONFIRM` → `LEADER_APPROVAL`。全部通过后，状态变为 `APPROVED`，同时生成调整前后快照并写入审计日志。

### 16.6 查询审计日志

```http
GET /api/v1/audit-logs?action=ADJUST_APPLY,ADJUST_DECIDE&occurredAtFrom=2026-01-01T00:00:00+08:00&occurredAtTo=2026-12-31T23:59:59+08:00&page=1&pageSize=20&sort=occurredAt:desc
```

导出同样条件的日志：

```http
POST /api/v1/exports
Idempotency-Key: 5d4c3b2a-1f0e-4d9c-8b7a-6f5e4d3c2b1a
```

```json
{
  "type": "AUDIT_LOGS",
  "params": {
    "action": ["ADJUST_APPLY", "ADJUST_DECIDE"],
    "occurredAtFrom": "2026-01-01T00:00:00+08:00",
    "occurredAtTo": "2026-12-31T23:59:59+08:00"
  }
}
```
