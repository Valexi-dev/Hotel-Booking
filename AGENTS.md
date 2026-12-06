# AGENTS.md

本文件是本项目的强制协作约束，适用于所有参与该项目的 AI 助手与开发者。

## 1. 依赖、工具与缓存必须留在项目内

- 所有需要下载、安装的依赖、运行时、CLI 工具、压缩包、安装包、缓存、日志、临时文件，**必须**存放在当前项目目录内（例如 `./tools`、`./.cache`、`./.m2`、`./.npm-cache`）。
- **严禁**安装或写入以下全局/用户级位置（包括但不限于）：
  - `C:\Program Files`、`C:\Program Files (x86)`、`C:\ProgramData`
  - `%USERPROFILE%`（如 `C:\Users\<user>\.m2`、`.npm`、`.gradle`、`AppData`）
  - 系统 `PATH`、系统环境变量、Windows 服务、注册表
- 不得把任何工具加入系统 `PATH`。需要时仅在单次命令中通过临时环境变量或绝对路径调用。
- 需要配置包管理器缓存时，显式指向项目内目录，例如：

```powershell
# Maven
mvn -Dmaven.repo.local="$PWD\.m2" ...
$env:MAVEN_USER_HOME = "$PWD\.maven"

# npm
npm install --cache "$PWD\.npm-cache"

# pip
python -m pip install --target "$PWD\.pydeps" --cache-dir "$PWD\.pip-cache" <package>
```

- 若某依赖只能全局安装，**停止并说明原因**，等待用户明确同意后再继续，不得擅自安装。

## 2. 严禁改动项目以外的任何文件

- 只能创建、修改、删除当前项目目录（`d:\gpt临时\Hotel-Booking`）内的文件。
- **禁止**修改、添加或删除项目目录之外的任何文件、目录、系统设置、环境变量、服务或注册表项。
- 不得在用户主目录、桌面、临时系统目录（如 `C:\Windows\Temp`）中创建脚本、缓存或输出。项目相关的临时脚本请放在项目内并在用完后清理，或使用 `.tmp/`（已被忽略）。
- 如果任务需要项目外的写操作，先向用户说明并取得同意。

## 3. 项目内目录约定

| 目录 | 用途 |
|---|---|
| `frontend/node_modules` | 前端依赖（已存在） |
| `.m2` | Maven 本地仓库（后端依赖） |
| `tools/` | 便携式工具与运行时（如 Maven、MySQL 便携版） |
| `.cache/` / `.npm-cache/` / `.pip-cache/` | 各类缓存 |
| `.tmp/` | 临时脚本与中间产物 |

以上目录均已加入 `.gitignore`，不得提交到仓库。

## 4. 启动与验证

- 后端（Spring Boot）需要 Java 21、Maven、MySQL。缺失时按第 1 条将 Maven 放入 `tools/`、MySQL 便携版放入 `tools/` 且数据目录置于项目内，不得安装为系统服务。
- 前端：`cd frontend && npm run dev`。
- 所有命令默认在项目目录内执行（`cwd` 指向项目路径）。
