# Halo v1.6.1 安全维护审计记录

- 审计基线：官方标签 `v1.6.1`（`72f6a0898`）
- 对比上游：`v1.6.1..main`（审计时 `main` 为 `ee52cd97d`，共 4,737 个提交）及 GitHub Security Advisories
- 维护原则：**只基于 Halo v1.6.1 修复漏洞，不引入 v2 新功能，完整迁移到 Spring Boot 3.x / Java 17 / Jakarta / H2 2.x，并自动迁移 v1.6.1 的 H2 数据库**

## 1. 漏洞复核与修复

### 1.1 Stored XSS / 任意文件上传（CVE-2023-27164、CVE-2023-33528、CVE-2024-56156、CVE-2025-44593、GHSA-99mc-ch53-pqh9）

适用问题：
- 通过 Markdown 导入/富文本内容注入 `<script>`、事件处理器、`javascript:`/`data:` URL 等内容，查看文章时触发存储型 XSS。
- 上传附件时可直接上传 `.html`、`.svg`、`.js`、`.jsp` 等可执行/主动内容，或利用混合文件类型（polyglot）绕过类型检测。

修复：
- 新增 `HtmlSanitizer`，在 Markdown 渲染输出（`MarkdownUtils`）以及文章/页面/日志内容读取输出（`PostAssembler`、`SheetAssembler`、`JournalServiceImpl`）时清洗脚本、事件属性、危险 URL、危险标签（`script`/`svg`/`object`/`embed`/`form` 等），保留常规正文、链接、图片、表格、代码块及视频 iframe（http/https/协议相对地址）。
- 新增 `FileUploadSecurityUtils`，在 `FileHandlers.upload` 统一校验文件名、危险扩展名（含复合扩展名）、主动 Web 内容特征、图片魔数与扩展名匹配；忽略客户端伪造的 `Content-Type`，改为按扩展名推导安全类型。
- 新增 `SecurityHeadersFilter`：全局 `X-Content-Type-Options: nosniff`、`Referrer-Policy`；对上传目录响应增加 CSP sandbox，防止上传内容在浏览器中被当作页面/脚本执行。
- 修复错误页/密码页模板（`error.ftl`、`post_password.ftl`）的反射/存储 XSS，对输出做 HTML/JS 转义。
- 修复站点设置（favicon/logo/SEO）未转义导致的存储型 XSS（GHSA-cfgg-7xw9-788j）：`FreemarkerConfigAwareListener`、`OptionProvideService` 及文章/分类模型对输出做 HTML 转义。

### 1.2 SSRF（CVE-2022-32995、GHSA-5qw7-wc23-wpmm，以及上游 #10982）

适用问题：
- 远程主题下载（ZIP/Git）可请求内网、回环、链路本地、云元数据地址；重定向未校验；HTTPS 客户端关闭证书校验。

修复：
- 新增 `HttpSecurityUtils`，仅允许 `http/https`，解析并拦截所有非公网地址（含 IPv4 私有/保留段、IPv6 ULA/文档段、IPv4-mapped/compatible/NAT64/6to4 嵌套地址）。
- `ZipThemeFetcher` 禁用自动重定向，手动校验每一跳重定向目标；限制响应体大小（200MB）；校验 HTTP 状态码。
- `GitThemeFetcher` 在克隆前校验 Git URL scheme/host，限制克隆超时。
- `ThemeServiceImpl.downloadZipAndUnzip` 增加 URL 校验；`HttpClientUtils` 移除 trust-all SSL 与 `NoopHostnameVerifier`，恢复系统证书与主机名校验。

### 1.3 路径穿越 / 任意文件读写

适用问题与上游对照：
- `GHSA-h8wj-chr2-hf66` 备份下载路径穿越；`GHSA-xx62-rmrm-6222` 主题安装路径穿越；`GHSA-22fw-rw7p-p662` 文章模板路径穿越；`c0de760fd` 迁移下载路径穿越；`997a73d81` 主题/资源路径穿越；`b926fd0eb`（已在 1.6.1 中）静态文件重命名穿越。

修复：
- `FileUtils.checkDirectoryTraversal` 统一做绝对化/规范化校验，并增加真实路径（symlink）校验，修复相对路径、父路径未规范化导致的问题。
- `FileUtils.unzip` 增加 ZIP 条目数与解压总大小上限，防止 zip bomb。
- `BackupController` 所有 `filename` 获取/下载路径先做目录穿越校验，下载响应头改用 `ContentDisposition` 防止文件名头注入；`BackupServiceImpl.backupWorkDirectory` 对备份选项做路径约束。
- `ThemeRepositoryImpl.attemptToAdd` 校验主题 id 不允许路径分隔符/`..`，目标路径必须位于主题根目录内。
- 主题模板读取/保存、静态资源保存/重命名、附件文件删除（`LocalFileHandler.delete`）均使用加强后的目录穿越校验。
- 错误/404 页面不再原样输出未转义的请求/异常信息。

### 1.4 内容预览授权（GHSA-q5gm-3hgq-5xf7 / 上游 #10987 同类问题）

适用问题：
- 预览令牌仅缓存 `token -> token`，任意有效预览令牌可用于预览其他文章/页面草稿。

修复：
- 新增 `PreviewTokenUtils`，预览令牌与资源类型 + 资源 id 绑定；后台生成预览链接与前台预览校验均使用绑定后的 key。

### 1.5 未发布内容/敏感字段泄露与越权

适用问题：
- 内容 API（`/api/content/**`）按 id/slug 查询文章、页面、日志时未校验发布状态，可读取草稿/回收站/私密日志；评论接口也未校验目标状态。
- 内容 API 返回的 `BasePostSimpleDTO` / `CategoryDTO` 包含 `password` 字段，可能泄露文章/分类密码；归档接口同样存在该问题。
- 管理员令牌在账号过期后仍可使用；修改/重置密码后旧令牌未失效。
- 找回密码验证码可被暴力尝试，且未做常量时间比较；重置接口缺少错误次数限制。
- 登录与 TOTP 验证缺少失败次数限制。
- CORS 对任意 Origin 反射并允许携带凭证。

修复：
- 内容 API 仅允许访问已发布内容（文章额外兼容 `INTIMATE` 并执行密码/分类认证检查），草稿/回收站返回 404；页面/日志评论与点赞前校验目标为已发布/公开状态。
- `PostRenderAssembler`、`SheetRenderAssembler` 清空响应中的 `password` 及关联分类 `password`；内容分类接口与归档输出同步清理；主题渲染同样不暴露密码。
- 登录/TOTP 失败次数限制（按 IP + 用户名计数）；密码重置验证码错误最多 5 次并删除验证码，使用 `MessageDigest.isEqual` 比较；邮箱/用户名校验忽略大小写；密码重置/修改后失效旧 access/refresh token；管理员过滤器校验账号过期时间。
- CORS 不再对任意 Origin 返回 `Access-Control-Allow-Credentials: true`（管理端/API 使用显式 token header，不依赖跨域 Cookie）。
- 日志文件读取接口限制行数范围，避免异常参数造成资源消耗。

### 1.6 依赖漏洞升级

| 组件 | v1.6.1 | 升级后 |
|---|---|---|
| Gradle Wrapper | 7.4 | 7.6.4 |
| Checkstyle | 8.39 | 12.1.0（适配 `JavadocMethod`/`accessModifiers` 配置，并整理 Jakarta 导入顺序） |
| Java | 11 | 17 |
| Spring Boot | 2.5.12 | 3.5.16（最新 3.x） |
| Spring Framework | Boot 默认 | 6.2.19 |
| Jetty | Boot 默认 | 12.0.42 |
| Hibernate ORM | Boot 默认（5.4.33） | 6.6.59.Final |
| Jackson | Boot 默认 | 2.22.4 |
| SnakeYAML | 1.30 | 2.7 |
| Log4j 2 | 2.17.1 | 2.26.1 |
| Logback | Boot 默认 | 1.5.38 |
| FreeMarker | Boot 默认 | 2.3.35 |
| Flyway | 7.15.0 | 11.20.3（含 flyway-mysql） |
| H2（运行时） | 1.4.199 | **2.6.260**；仅迁移阶段隔离加载 `legacy-h2-1.4.199.jar` |
| Springfox | 3.0.0 | 移除，改用 Springdoc OpenAPI 2.10.3 |
| Jakarta EE | `javax.*` | `jakarta.servlet` / `jakarta.persistence` / `jakarta.validation` / `jakarta.mail` / `jakarta.activation` / `jakarta.annotation`（Boot 3.5 管理版本） |
| commons-fileupload | 1.4 | 移除（改用 Spring Boot 3 标准 Servlet multipart） |
| commons-lang3 | 3.12.0 | 3.22.0 |
| commons-io / commons-compress / commons-text / commons-codec | 旧版 | 2.22.0 / 1.28.0 / 1.15.0 / 1.23.0 |
| Gson | 旧版 | 2.15.0 |
| httpclient | 4.5.13 | HttpClient 5（httpclient5 5.6.6 / httpcore5 5.4.1）；OBS 使用 OkHttp 5.5.1 |
| JGit | 5.9.0 | 7.8.1（Java 17 可用的最新 7.x；8.x 需要 Java 25） |
| flexmark | 0.62.2 | 0.64.8 |
| jsoup | 1.14.3（仅测试） | 1.24.1（运行时清洗） |
| Guava | 31.0.1-jre | 33.8.0-jre |
| commons-imaging | 1.0-alpha3 | 1.0.0-alpha6（适配 ImagingException） |
| thumbnailator | 0.4.14 | 0.4.21 |
| zxing | 3.4.1 | 3.6.0 |
| java-diff-utils | 4.11 | 4.18 |
| MySQL Connector | `mysql:mysql-connector-java` 由 Boot 管理 | `com.mysql:mysql-connector-j`（Boot 管理） |
| BouncyCastle | bcprov-jdk15on 1.70 | bcprov-jdk18on 1.79 |
| Byte Buddy | Boot 管理 | 1.18.18 |
| 华为 OBS SDK | 3.21.4 | 3.26.9 |
| MinIO SDK | 7.1.4 | 9.0.4 |
| 七牛 SDK | 7.8.0 | 7.19.0 |
| 阿里云 OSS SDK | 3.13.2 | 3.18.5 |
| 百度 BOS SDK | 0.10.36 | 0.10.450 |
| 腾讯云 COS SDK | 5.6.61 | 5.6.283 |
| 又拍云 SDK / leveldb / template-inheritance | 4.2.3 / 0.12 / 0.4.RELEASE | 已是当前最新，保持不变 |

说明：
- 已排除旧版 `log4j:log4j`、`log4j-1.2-api`、`bcprov-jdk15on` 传递依赖，以及百度 SDK 传递的旧 `com.sun.xml.bind` 重复 JAXB 依赖；补齐 SnakeYAML 2.x、Jackson、Spring Framework、Jetty 等安全版本。
- `build.gradle` 使用 Boot 3.5.16 作为基线，并显式覆盖 Spring Framework 6.2.19、Hibernate 6.6.59.Final、Jetty 12.0.42、Jackson 2.22.4、Logback 1.5.38、SnakeYAML 2.7、FreeMarker 2.3.35、Flyway 11.20.3、H2 2.6.260 等版本。
- JGit 8.x 编译产物需要 Java 25，当前使用 Java 17，因此固定 7.8.1。

### 1.7 H2 数据库自动迁移与兼容

- 应用运行时使用 H2 2.6.260；启动时由 `LegacyH2DatabaseMigrator`（`BeanFactoryPostProcessor`，在 DataSource 初始化前执行）自动处理 v1.6.1 的 H2 1.4.199 `.mv.db`（以及兼容 `.h2.db`）文件：
  - 使用隔离 `URLClassLoader` 加载打包在 `classpath:/migration/legacy-h2-1.4.199.jar` 的旧 H2 驱动，避免与运行时 H2 2.x 冲突；
  - 通过旧驱动执行 `SCRIPT TO ... CHARSET 'UTF-8'` 导出完整 SQL；
  - 使用流式 `LegacyH2SqlPreprocessor` 兼容转换 H2 1.4 导出脚本：将 `CREATE PRIMARY KEY ... ON ...` 转为 H2 2.x 的 `ALTER TABLE ... ADD CONSTRAINT ... PRIMARY KEY`，将 `SYSTEM_LOB_STREAM` 的旧表结构 `BDATA BINARY` 转为 `VARBINARY`，并将 H2 1.4 导出的大 BLOB 十六进制字符串块改为 `X'...'` 二进制字面量，保证大 CLOB/BLOB 数据完整迁移；
  - 将原数据库文件重命名保留为 `*.mv.db.halo161.bak`（已存在时追加时间戳）；
  - 使用 H2 2.x `RunScript` 导入新库；
  - 失败时删除未完成的新库文件并恢复原始备份文件，再抛出启动异常。
- Flyway 执行历史迁移脚本时，对 H2 URL 自动追加 `MODE=MySQL` 以兼容 `ALTER TABLE ... MODIFY` 语法；迁移完成后业务连接仍使用常规 H2 2.x 模式。
- `LegacyH2DatabaseCompatibilityTest` 使用真实 Halo v1.6.1 生成的 `src/test/resources/legacy-h2/halo.mv.db`（测试前通过 H2 1.4 驱动注入 30KB 以上 CLOB 以触发 `SYSTEM_LOB_STREAM` 导出）验证：自动迁移到 H2 2.x、管理员/文章/安装状态及大 CLOB 内容保留、`.mv.db.halo161.bak` 备份存在、迁移后可正常新增分类数据。`LegacyH2DatabaseMigratorLobTest` 另外验证 50KB CLOB + 50KB BLOB 独立数据库迁移；`LegacyH2SqlPreprocessorTest` 验证旧 SQL 兼容转换逻辑。另使用 fat jar 实际启动验证迁移日志、备份、首页渲染与安装状态。
- 项目版本号已从官方标签遗留的 `1.6.0-SNAPSHOT` 修正为 `1.7.0`，构建产物为 `halo-1.7.0.jar`，`/version` 与程序版本保持一致。
- H2 1.4.x 的历史 JNDI 风险（CVE-2021-42392 / CVE-2022-23221）不再作为运行时数据库存在；仍保持 `spring.h2.console.enabled=false`（含 `application-dev.yaml`），不暴露 H2 Console。

### 1.8 Spring Boot 3 / Jakarta 迁移兼容修复

- **显式 ID 生成**：`CustomIdGenerator` 适配 Hibernate 6，实现 `BeforeExecutionGenerator` 并重写 `generatedOnExecution`，显式指定 id 时使用赋值 ID，id 为空时使用数据库 identity，保持备份恢复/导入行为。
- **Hibernate 6 查询**：`PostServiceImpl.buildSpecByQuery` 的文章搜索子查询从 `criteriaBuilder.in(root)` 调整为 `criteriaBuilder.in(root.get("id"))` 且子查询改为 `Subquery<Integer>`，修复 Hibernate 6 `BasicEntityIdentifierMappingImpl cannot be cast to EntityValuedModelPart` 导致 `/search` 与 `/api/content/posts/search` 500 的问题。
- **元描述双重转义**：`BasePostServiceImpl.generateDescription` 将渲染 HTML 清理后的实体（如 `-&gt;`）还原为纯文本，调用方统一转义一次，保持 v1.6.1 页面 meta description 输出并继续防护 XSS。
- **fat jar 主题复制**：`StartedListener.initThemes` 适配 Spring Boot 3.2+ `jar:nested:` 文件系统（根路径为 `BOOT-INF/classes`），修复打包后默认主题未复制导致首页 400 的问题。
- **URL 匹配**：`HaloMvcConfiguration.configurePathMatch` 显式保留 v1.6.1 的后缀匹配与传统斜杠兼容，并读取 `spring.mvc.pathmatch.use-suffix-pattern` 配置（默认 `true`）。
- **multipart**：移除 `CommonsMultipartResolver`，使用 Boot 3 标准 Servlet multipart（保留 `max-file-size`、`max-request-size`、`resolve-lazily` 配置）；验证 POST 上传与 PUT 主题升级 multipart 解析。
- **错误处理**：`DefaultErrorController` 解包 Spring 6 的 `ServletException` 包装，保持 Halo 异常 HTTP 状态和消息。
- **Springdoc**：替换 Springfox 为 Springdoc OpenAPI，按 `admin` / `content` 分组生成 `/v3/api-docs/admin`、`/v3/api-docs/content`，支持 `/swagger-ui.html` 跳转和静态 UI 资源；保留 `springfox.documentation.enabled` 开关。`HaloRequestMappingHandlerMapping` 保留 `/swagger-ui/**` 静态资源旁路。
- **Actuator**：Boot 3 的 `httpexchanges` 映射到兼容路径 `/api/admin/actuator/httptrace`；`management.endpoint.env.show-values=always` 保持原环境信息响应行为。
- **配置**：`application-dev.yaml` 的 Redis 配置迁移到 `spring.data.redis.*`，H2 Console 关闭；`application.yaml` 增加 Springdoc 配置；移除旧 `swagger-ui` 静态处理器依赖，保留 `/webjars/**`。
- **依赖冲突**：排除百度 SDK 旧传递依赖 `com.sun.xml.bind`（与 Jakarta JAXB 4 的 `org.glassfish.jaxb:jaxb-core` jar 同名冲突）。

## 2. 复核但不适用于 v1.6.1 的上游提交/公告

以下为 v2 专属或 v1.6.1 不存在对应功能/攻击面的项目，已复核但不移植新功能：
- `halo2shell` / CVE-2026-160777、CVE-2026-160778：属于 **HaloPSA（Halo Service Solutions 的 IT 服务台产品）**，并非本仓库 `halo-dev/halo`，不适用于 Halo CMS v1.6.1。
- GHSA-xj5w-32gc-7w6m（v2 备份恢复任意扩展恢复）、GHSA-xh3f-46wv-rhg4（v2 RBAC Role 自编辑）、GHSA-9m7h-m333-p7vx（v2 Console 用户详情泄露密码哈希）、GHSA-49m8-xrv9-7gqq（v2 Thymeleaf SpEL）、GHSA-vjcq-j7mv-f7qc（v2 Tracker）、GHSA-gj52-hph7-p84x（v2 OAuth redirect_uri）、GHSA-9mxp-cvj2-w5f9（v2 资源级 RBAC）、GHSA-xx62-rmrm-6222 的 v2 插件/扩展实现等：v1.6.1 无对应功能；其中与 v1.6.1 同类的主题安装/模板路径穿越、内容预览授权、站点设置 XSS 已按 v1.6.1 代码结构实现修复。
- v2 OAuth2/JWT/PAT/Remember-Me/插件沙箱/Thymeleaf 相关安全修复：v1.6.1 未使用对应实现，不引入新认证/插件功能。
- v2 前端（`ui/`）依赖升级与 `halo-admin` 静态资源：v1.6.1 仓库未包含 `halo-admin` 源码，仅有预构建静态资源；本次未重写/重建后台前端，避免引入新功能。

## 3. 回归验证

已新增并通过的安全回归测试：
- `run.halo.app.utils.HttpSecurityUtilsTest`：SSRF URL/私网/IPv6 嵌套地址拦截。
- `run.halo.app.utils.HtmlSanitizerTest`：脚本、事件属性、危险 URL/标签清理及安全内容保留。
- `run.halo.app.utils.FileUploadSecurityUtilsTest`：危险扩展名、混合文件、图片魔数校验。
- `run.halo.app.security.util.PreviewTokenUtilsTest`：预览令牌资源绑定。
- `run.halo.app.utils.ContentSecurityTest`：内容输出清洗、密码字段移除、Markdown 清洗、目录穿越校验。
- `run.halo.app.service.AdminSecurityTest`：登录失败锁定、密码重置验证码尝试次数限制。
- `run.halo.app.legacy.LegacyH2DatabaseCompatibilityTest`：真实 v1.6.1 H2 数据库自动迁移到 H2 2.x，校验数据、H2 2.x 版本与旧库备份。
- `run.halo.app.it.IndexPageRequestTest`：Boot 3.5 fat/classpath 主题复制、首页渲染与 RSS/Atom 链接回归（已初始化主题子模块）。

兼容性测试修复：
- `DisableOnConditionAspectTest`：适配 Spring 6 抛出 `jakarta.servlet.ServletException`（原 `NestedServletException`）。
- `RecoveryServiceTest`：按 UTF-8 读取测试资源，避免 Windows 默认 GBK 编码导致 JSON 解析失败。
- `RedisCacheStoreTest`：适配 embedded-redis 1.4.4 API 与 `IOException` 声明。

完整 `./gradlew test` 结果：**302 tests completed, 9 failed, 14 skipped**。其中 9 个失败均已在官方 `v1.6.1` 基线 worktree 的同一 Windows 环境下复现（完全一致的既有平台失败）：
- `FilePathDescriptorTest` 5 项（Windows 路径分隔符）
- `DirectoryAttackTest.compareDirectorySuccessfullyTest2`（Windows 盘符根路径）
- `FileUtilsTest.findRootPathIgnoreTest`（Windows 对 `.git` 的隐藏属性判断）
- `GitTest.mergeTwoLocalRepo`（Windows CRLF 换行）
- `URITest.createURITest`（Windows 用户目录反斜杠 URI）
安全测试、Boot 3 迁移相关测试及 `LegacyH2DatabaseCompatibilityTest` 全部通过。

## 4. 原版 v1.6.1 逐接口/功能对比回归

采用官方 `v1.6.1` 标签 worktree 构建原版 jar，与升级后的 Boot 3 jar 在不同端口/独立工作目录并行启动，并分别初始化相同数据后对比：

- **映射清单**：通过 Actuator `mappings` 对比原版与新版，共 271 个唯一映射签名（路径、HTTP 方法、参数、Header、consumes/produces），除根路径 `/` 在 Spring 6 中空字符串参数表现形式差异外一致。
- **只读接口对比**：142 次对比调用，覆盖 `/api/admin/**`（用户、选项、统计、文章、页面、分类、标签、菜单、链接、图库、日志、评论、主题、备份、日志、静态资源、附件、Actuator）与 `/api/content/**`（文章、页面、分类、标签、归档、菜单、链接、图库、日志、选项、主题、统计、用户、评论）及前台首页、归档、分类、标签、搜索、页面、文章、RSS/Atom、Sitemap、robots、后台静态资源、主题静态文件。
- **写操作/流程对比**：143 次对比操作，覆盖分类/标签/文章/页面/日志/链接/图库/菜单 CRUD、文章发布/草稿内容/点赞、页面 CRUD、评论创建/审核/更新/删除、主题设置与模板文件、选项保存、静态文件目录创建/上传/保存/重命名/删除、附件上传/更新/删除/下载、备份导出/下载/删除、Markdown 导入导出、邮件测试连接、用户资料/密码校验、登录预检等。
- **补充验证**：Springdoc 开启后 `/swagger-ui.html` 跳转、`/swagger-ui/index.html` 与静态资源、`/v3/api-docs/admin`、`/v3/api-docs/content` 正常；fat jar 直接启动真实 v1.6.1 H2 文件自动迁移成功并生成备份、首页 200；静态资源上传后可访问；主题模板读取保存、文章状态/草稿内容、批量接口等补充回归通过。
- 对比中发现并修复的迁移回归问题：
  1. Hibernate 6 下 `/search` 与 `/api/content/posts/search` 报 `ClassCastException`（已修复 `PostServiceImpl` Criteria 子查询）。
  2. 页面/文章自动生成的 meta description HTML 实体被二次转义为 `&amp;gt;`（已修复 `BasePostServiceImpl.generateDescription`）。
- 已确认的预期差异（均来自既有安全加固或 Boot 3 版本变化，不属于功能丢失）：
  - 内容 API DTO 中 `password` 由 `""` 变为 `null`（移除密码字段泄露修复）；
  - 上传文件 `mediaType` 改为按扩展名推导（忽略客户端伪造 Content-Type）；
  - 站点 SEO/favicon/logo 等选项在页面输出时进行 HTML 转义；
  - 页面/日志评论接口对未发布/不存在目标返回 404；主题上传非法压缩包由旧版 500 改为 400；
  - `environments` 返回 H2 2.6.260；Actuator metrics/env 内容随 Boot 3 指标/属性结构变化；Spring 6 405 文案变化；选项列表查询的 id/排序/时间字段天然有差异；
  - 备份文件名随机后缀/文件大小、MFA 随机二维码属正常随机数据；邮箱/外部云存储未连接真实第三方账号，仅验证 Bean 初始化、配置错误路径和本地处理路径。

