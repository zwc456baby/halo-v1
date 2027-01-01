# AI 维护规则（Halo v1.6.1 安全维护分支）

本仓库是 **Halo v1.6.1 官方版本的安全维护分支**（分支 `security/v1.6.1`，基于标签 `v1.6.1`），并已整体迁移到 **Spring Boot 3.5.x / Java 17 / Jakarta / H2 2.x** 技术栈。

## 长期维护约定

- **只基于官方 Halo v1.6.1 修复漏洞**，不升级到 Halo v2，不移植 v2 的新功能、插件体系、权限模型、UI 或数据库结构变更。
- **保持 v1.6.1 的现有功能和 HTTP/API 行为兼容**；仅进行安全加固、漏洞修复、依赖升级、Spring Boot 3/Jakarta 迁移和必要的兼容性修复。
- **必须继续支持 v1.6.1 版本的 H2 数据库文件直接启动**（无需用户手工迁移数据库）。
  - 应用运行时使用 H2 `2.6.260`；启动早期由 `LegacyH2DatabaseMigrator` 检测 v1.6.1 的 H2 1.4.199 数据库文件，使用隔离类加载的 `legacy-h2-1.4.199.jar` 导出 SQL，再导入 H2 2.x 格式。
  - 迁移前会把原数据库文件保留为同目录下的 `*.mv.db.halo161.bak`（或 `*.h2.db.halo161.bak`），迁移失败时回滚恢复原文件。
  - v1.6.1 的历史 SQL 迁移脚本（`src/main/resources/migration/V*.sql`）含 `ALTER TABLE ... MODIFY` 语法，`StartedListener` 在执行 Flyway 时对 H2 自动追加 `MODE=MySQL` 兼容。
  - 已通过 `LegacyH2DatabaseCompatibilityTest` 使用真实 v1.6.1 生成的 H2 文件做自动迁移回归测试（校验数据保留、H2 2.x 产品名和旧文件备份）。
  - H2 Web Console 必须保持关闭（`spring.h2.console.enabled=false`，`application-dev.yaml` 同样关闭）。
- 未来处理安全问题时，先对比官方仓库 `v1.6.1..main` 的提交和 GitHub Security Advisories，只回移适用于 v1.6.1 的修复，并记录到 `SECURITY_AUDIT.md`。
- 不直接合并 `main` 或 release-2.x 分支；不要引入 v2 新功能（如 WebFlux 重写、v2 插件体系、v2 权限模型、v2 前端等）。技术栈保持 Spring Boot 3.x + Jakarta + Java 17。
- 依赖升级优先选择与 Java 17 + Spring Boot 3.5.x 兼容的已修复版本；不要为了“升级”而引入新功能依赖。Springfox 已由 Springdoc OpenAPI 替代，保留 `springfox.documentation.enabled` 配置兼容性（Swagger UI：`/swagger-ui.html`，分组文档：`/v3/api-docs/admin`、`/v3/api-docs/content`）。
- 新增/修改安全行为或兼容行为时必须补充回归测试；至少保留并运行：
  ```bash
  ./gradlew test --tests "run.halo.app.legacy.LegacyH2DatabaseCompatibilityTest"
  ./gradlew test --tests "run.halo.app.utils.HttpSecurityUtilsTest"
  ./gradlew test --tests "run.halo.app.utils.HtmlSanitizerTest"
  ./gradlew test --tests "run.halo.app.utils.FileUploadSecurityUtilsTest"
  ./gradlew test --tests "run.halo.app.utils.ContentSecurityTest"
  ./gradlew test --tests "run.halo.app.service.AdminSecurityTest"
  ./gradlew test --tests "run.halo.app.it.IndexPageRequestTest"
  ```
- 本仓库无 v1.6.1 对应的前端源码（`src/main/resources/admin` 为预构建静态资源），涉及后台 UI 的安全问题需谨慎处理，不要手工破坏静态资源。

## 常用命令

- 编译：`./gradlew compileJava compileTestJava`
- 单元测试：`./gradlew test --tests "..."`（Windows 下存在 9 个与原版 v1.6.1 基线完全一致的既有失败：路径分隔符/隐藏目录/CRLF/URI，见 `SECURITY_AUDIT.md`）
- 构建：`./gradlew bootJar`
- 数据库自动迁移回归：`./gradlew test --tests "run.halo.app.legacy.LegacyH2DatabaseCompatibilityTest"`

## 安全审计文档

所有漏洞复核结果、依赖升级清单、Spring Boot 3 迁移兼容修复、非适用项、逐接口/功能回归记录见 [`SECURITY_AUDIT.md`](SECURITY_AUDIT.md)。
