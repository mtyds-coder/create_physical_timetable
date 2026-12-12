# libs

编译用的第三方模组 jar 放在这里。**这些文件不进 Git**（体积大，且是别人的模组，
不适合随本仓库再分发），换机器 / 重新 clone 后需要自己补齐。

## 需要哪些文件

| 文件 | 来源 |
|---|---|
| `create-1.21.1-6.0.10.jar` | Create 6.0.10（CurseForge / Modrinth） |
| `flywheel-neoforge-1.21.1-1.0.6.jar` | Flywheel 1.0.6（Create 的运行依赖） |
| `ponder-neoforge-1.0.82+mc1.21.1.jar` | Ponder（Create 的运行依赖） |
| `Registrate-MC1.21-1.3.0+67.jar` | Registrate（Create 的运行依赖） |
| `sable-neoforge-1.21.1-2.0.6.jar` | Sable 2.0.6（子世界物理） |
| `sable-companion-common-1.21.1-1.6.0.jar` | 从 `sable-neoforge` jar 内的 `META-INF/jarjar/` 解出来 |
| `simurail-0.1.6+mc1.21.1.jar` | Create Simurail 0.1.6（Modrinth） |

## 最省事的办法

直接从这个整合包的 `mods/` 目录里复制：

```
D:\AppData\Minecraft- Java Edition\.minecraft\versions\Create Railway\mods\
```

除了 `sable-companion-common` 需要从 sable jar 里解出来，其余都在那个目录下。

解 sable-companion 的命令（PowerShell）：

```powershell
Add-Type -AssemblyName System.IO.Compression.FileSystem
$z = [System.IO.Compression.ZipFile]::OpenRead("libs\sable-neoforge-1.21.1-2.0.6.jar")
$e = $z.Entries | Where-Object { $_.FullName -match "sable-companion-common.*\.jar$" }
[System.IO.Compression.ZipFileExtensions]::ExtractToFile($e, "libs\sable-companion-common-1.21.1-1.6.0.jar", $true)
$z.Dispose()
```

补齐后 `./gradlew build` 即可。
