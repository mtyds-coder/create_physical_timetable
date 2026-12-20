# 版本号约定

> 适用于本仓库。

- 版本号由**用户指定**。
- **每次发版前先问用户**，不要自己改 `gradle.properties` 里的 `mod_version`。
- 用户会给出形如 `0.2.0-alpha1-build.1` 的版本号，照写即可。

## FML 对版本号的硬规则（fml loader 4.x）

| 字段 | 规则 |
|---|---|
| `mod_id` | `^[a-z][a-z0-9_]{1,63}$`（小写字母开头，只允许 a-z 0-9 _） |
| `mod_version` | 必须匹配 `^\d+.*`，即**必须以数字开头**；后面由 Maven `DefaultArtifactVersion` 解析 |
| `versionRange` | Maven `VersionRange.createFromVersionSpec`，如 `[1.0,2.0)`、`[1.0,)`、`[1.0]` |

排序语义（Maven `ComparableVersion`）：

```
alpha < beta < milestone < rc < snapshot < 正式版 < sp
1.0 == 1.0.0        1.10 > 1.2        1.0.0+mc1.21.1 > 1.0.0
```

注意：`v1.0.0` 这种带 `v` 前缀的**不合法**（git tag 可以带，mod 版本不行）。
