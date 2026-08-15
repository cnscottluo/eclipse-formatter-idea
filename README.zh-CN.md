# Eclipse 代码格式化

[English](README.md) | **简体中文**

Eclipse 代码格式化将 Eclipse JDT 格式化能力集成到 IntelliJ IDEA。插件支持使用 Eclipse 格式化配置处理完整 Java 文件或选中的 Java 代码，并按 Eclipse 兼容的分组规则整理 import。

## 功能

- 通过 IntelliJ IDEA 的「重新格式化代码」操作，格式化完整 Java 文件或选中的 Java 代码。
- 使用 Eclipse 内置默认、Java Conventions 或自定义 Eclipse 配置。
- 读取 Eclipse `*.xml`、`*.prefs` 和 `*.epf` 格式化配置文件。
- Eclipse XML 包含多个 profile 时，可选择需要使用的 profile。
- 删除未使用的 import，并按手动分组或 Eclipse import 顺序文件排序。
- 通过状态栏或「快速切换方案」在 Eclipse 与 IntelliJ 格式化器之间切换。
- 通过项目级选项，在每次保存后自动格式化 Java 文件。
- 设置界面支持英文、简体中文，以及跟随 IDE 界面语言的「自动」选项。
- 按项目保存设置。

## 环境要求

- IntelliJ IDEA 2025.3 或更高版本（构建号 253+）
- IDE 已启用 Java 支持

插件内置 Eclipse JDT 2026-03（`org.eclipse.jdt.core` 3.45.0），无需单独安装 Eclipse。

## 安装

### 从 JetBrains Marketplace 安装

1. 打开「设置/偏好设置 → 插件 → Marketplace」。
2. 搜索「Eclipse Code Formatter」。
3. 选择「安装」。IDE 提示时，重新启动 IDE。

### 从本地安装

1. 从 [GitHub Releases](https://github.com/cnscottluo/eclipse-formatter-idea/releases) 下载插件 ZIP。
2. 打开「设置/偏好设置 → 插件」。
3. 在齿轮菜单中选择「从磁盘安装插件」。
4. 选择下载的 ZIP。

## 快速开始

1. 打开「设置/偏好设置 → 其他设置 → Eclipse 代码格式化」。
2. 保持「使用 Eclipse 格式化 Java」为启用状态。
3. 选择格式化配置来源：
   - 「Eclipse 内置默认」
   - 「Java Conventions」
   - 「自定义配置文件」
4. 使用自定义配置时，选择 Eclipse `*.xml`、`*.prefs` 或 `*.epf` 文件。XML 包含多个 profile 时，在「Java formatter profile」中选择一个。
5. 选择「应用」或「确定」。
6. 对 Java 文件或选中的代码执行「代码 → 重新格式化代码」。

启用「整理 import」后，Java 代码格式化将依次删除未使用的 import、排序 import、执行 Eclipse 格式化，并删除行尾空格。

## 保存时格式化

在插件设置页启用「保存时格式化 Java 文件」。插件将在每次保存后，通过后台任务执行 Eclipse 格式化。此选项默认关闭，仅在「使用 Eclipse 格式化 Java」启用时生效。

使用插件提供的保存时格式化功能时，关闭 IntelliJ IDEA「工具 → 保存时的操作」中的「重新格式化代码」。同时启用两项功能会重复格式化。

## 整理 import

import 顺序支持以下来源：

- 「手动列表」：一项表示一个 import 组。同一组包含多个包前缀时，使用 `|` 分隔。
- 「配置文件」：使用 Eclipse `*.importorder` 文件，或包含 `org.eclipse.jdt.ui.importorder` 的 `*.prefs` 文件。

设置页支持单独配置静态 import 和未匹配 import 的分组位置。

## 切换格式化器

可通过以下任一方式切换当前项目使用的格式化器：

- Java 文件处于活动状态时，点击状态栏中的格式化器指示器。
- 打开「查看 → 快速切换方案」（Windows/Linux 使用 `Ctrl+~`，macOS 使用 `⌃~`），选择 Eclipse/IntelliJ 格式化器切换操作。

关闭 Eclipse 格式化器后，Java 代码将由 IntelliJ IDEA 自带格式化器处理。

## 界面语言

设置页支持「自动」「English」和「中文」。选择「应用」或「确定」后切换语言。「自动」在 IDE 界面语言为中文时使用简体中文，否则使用英文。

## 从源码构建

构建需要 JDK 21。

```bash
./gradlew test
./gradlew runIde
./gradlew buildPlugin
```

插件 ZIP 位于 `build/distributions/`。

## 支持与隐私

- 通过 [GitHub Issues](https://github.com/cnscottluo/eclipse-formatter-idea/issues) 反馈问题或提出功能建议。
- 插件仅在本地运行，不收集遥测数据，不上传源代码，也不传输格式化配置文件。

## 许可证

插件源码使用 [Apache License 2.0](LICENSE)。第三方软件及其许可证信息见 [THIRD_PARTY_LICENSES.md](THIRD_PARTY_LICENSES.md) 和 [NOTICE](NOTICE)。
