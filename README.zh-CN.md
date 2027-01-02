<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="https://csle.zeaon.dev/images/csle-dark.svg">
    <img src="https://csle.zeaon.dev/images/csle.svg" width="120" height="120" alt="中文表达式检查">
  </picture>
</p>

语言: 简体中文 | [English](./README.md)

检查字符串字面量表达式是否包含中文汉字，并可以在不同中文地区（中国大陆、台湾、香港）的用字和习惯用语之间快速转换，例如 程序 ⇄ 程式。

[使用文档](https://csle.zeaon.dev/docs/?p=jbp)

### 功能

- **实时检查**：编辑时标出字符串字面量中的中文，也可在支持的语言中检查文档注释。
- **快速转换**：使用快速修复在简体中文、台湾繁体、香港繁体和通用繁体之间转换字形和地区用语。
- **地区设置**：检查和转换的地区用语默认跟随 IDE 显示语言，也可分别设置为相同或不同的用语。
- **检查规则**：可按语言排除指定的函数调用、标签、属性和键名。
- **自定义词典**：按转换目标管理、导入和导出词条，自定义词条优先于内置词条。
- **批量检查**：扫描整个项目，批量应用选中的修改，并可一次撤销整批修改。重扫可复用未变化的结果。命中超过 500 条时，展开文件后再加载对应条目。
- **自动检查**：可在打开项目并完成索引 5 秒后自动在后台扫描，默认关闭。
- **配置管理**：可为每个项目单独保存设置，也可在所有项目间共享设置。

### 支持语言

- Dart
- HTML/CSS
- Java
- JavaScript and TypeScript
- JSON 和 JSONC（只检查字符串值，跳过键名）
- Kotlin
- PHP
- Properties
- Python
- XML
- YAML

YAML 和 Properties 只检查值，保留键名和注释。YAML 可按键名（如 `title`）或路径（如 `app.title`）排除，Properties 按完整键名（如 `app.title`）排除。

如果你想更多支持的语言，可以创建 [issue](https://github.com/amlzq/CsleInspection/issues)。

### 选择 IDE

[IntelliJ 插件](https://plugins.jetbrains.com/plugin/26834-chinese-expression-inspection)

[VSCode 扩展](https://marketplace.visualstudio.com/items?itemName=amlzq.csle-diagnostic)

### 感谢

[Opencc4j](https://github.com/houbb/opencc4j)

### 许可证

[Apache License 2.0](LICENSE)
