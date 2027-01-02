<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="https://csle.zeaon.dev/images/csle-dark.svg">
    <img src="https://csle.zeaon.dev/images/csle.svg" width="120" height="120" alt="Chinese Expression Inspection">
  </picture>
</p>

Language: English | [简体中文](./README.zh-CN.md)

Inspects string literal expressions for Chinese characters and quickly converts them to the wording and characters used in another Chinese-speaking region (Mainland China, Taiwan, Hong Kong), e.g. 程序 ⇄ 程式.

[User Guide](https://csle.zeaon.dev/docs/?p=jbp)

### Features

- **Live inspections**: Flag Chinese characters in string literals as you type and optionally check documentation comments in supported languages.
- **Quick fixes**: Convert characters and regional wording between Simplified Chinese, Traditional Chinese (Taiwan or Hong Kong), and general Traditional Chinese.
- **Regional settings**: The source and target variants default to the IDE language and can be set independently, even to the same variant.
- **Exclusion rules**: Exclude specific calls, tags, properties, and keys by language.
- **Custom dictionary**: Import and export mappings for each target variant to override built-in conversions.
- **Batch checks**: Scan the project, apply selected changes together, and undo the entire batch in one step. Repeat scans can reuse unchanged results. For more than 500 matches, expand a file to load its matches.
- **Automatic checks**: Optionally scan in the background five seconds after indexing finishes on project open (off by default).
- **Settings**: Keep separate settings for each project or share them across projects.

### Supported languages

- Dart
- HTML/CSS
- Java
- JavaScript and TypeScript
- JSON and JSONC (string values only)
- Kotlin
- PHP
- Properties
- Python
- XML
- YAML

YAML and Properties checks cover values only. To skip a YAML value, enter a key such as `title` or a path such as `app.title`. For Properties, enter the full key, such as `app.title`.

If you want more supported languages, new an [issue](https://github.com/amlzq/CsleInspection/issues).

### Select IDE

[IntelliJ plugin](https://plugins.jetbrains.com/plugin/26834-chinese-expression-inspection)

[VSCode extension](https://marketplace.visualstudio.com/items?itemName=amlzq.csle-diagnostic)

### Thanks

[Opencc4j](https://github.com/houbb/opencc4j)

### License

[Apache License 2.0](LICENSE)
