# 澎湃4 精简工具

小米澎湃（HyperOS 4）系统精简工具，需要 root（KernelSU）。卸载/冻结预装系统应用，收藏清单持久保存，系统更新后一键再卸。

**下载 APK**：到本仓库 [Releases](https://github.com/97159/hyperos-debloater/releases) 下载最新版 `hyperos-debloater.apk`，安卓手机浏览器打开即可直接下载安装。

当前版本：v1.4（versionCode 5），包名 `com.boss.hyperosdebloater`，minSdk 26。
APK SHA-256：`362339d3a6e87316bb8c49d01b71afb42d673643a0e11ce743e6cbcdff6cde83`

## 功能

- **卸载收藏清单**：默认预置 22 个已精简包，可勾选/全选、长按移出；一键卸载全部已安装收藏项、一键恢复。系统更新后被装回来的包，打开点一下即可重跑。
- **全部应用**：系统 + 用户应用全列表（不截断，滚动懒加载），支持搜索和筛选（全部/系统/用户/已收藏/已卸载·冻结），带应用图标。每个应用有单独的卸载/恢复/冻结/解冻按钮，不用先收藏。
- **遥测组件**：按来源分类——中国联通 SystemHelper、中国电信 AutoRegistration、中国移动 RegService、XiaoMi MiSightService + Analytics。每组可一键卸载/冻结/恢复，单行主空间 + 双开单独操作。
- **双开空间（XSpace）**：自动检测双开用户（`pm list users`，常见 user 999），可切换查看双开全部应用并单独操作；一键卸载可勾选同时处理双开同名包。注意：双开卸载重启后会被小米同步机制装回来，建议用冻结（`pm disable-user --user 999`）。
- **开机自动精简**：生成 KernelSU 模块到 `/data/adb/modules/hyperos-debloater-boot/`，开机后自动对收藏清单执行主空间卸载 + 双开冻结，解决重启复活。可开启/更新、关闭并卸载模块。
- **冻结/解冻**：`pm disable-user` / `pm enable`，比卸载温和，拿不准的先冻结试几天。
- 收藏清单本地持久保存，支持导入/导出 JSON（剪贴板/文件，合并导入，坏数据逐条跳过）。
- 卸载/冻结前自动备份收藏清单；操作历史记录最近 200 条。
- 状态准确区分：已安装 / 已冻结 / 已卸载可恢复 / 系统里不存在（主空间与双开分别显示）。
- 深色模式跟随系统。

卸载用 `pm uninstall --user 0`（只对当前用户，系统文件还在），恢复用 `pm install-existing --user 0`，理论可恢复。

## 用法

1. 安装 APK，打开应用。
2. KernelSU 弹窗点允许；没弹窗就去 KernelSU 管理器 → 超级用户里给「澎湃4 精简工具」授权 root，再重开应用（或点应用内「重新检测」）。
3. 收藏清单页点「一键卸载」，或到全部应用/遥测组件页单独操作。
4. 系统更新后，打开应用再点一次一键卸载；或开启「开机自动精简」让它开机自动处理。

## 风险提示

- 高风险项红色标注、卸载前弹确认：软件包安装程序、私密空间、系统安全组件、运营商服务（AutoRegistration）、MiTrustService、RegService、System Helper Service、SystemHelper。
- 软件包安装程序卸了可能装不了 APK，建议最后单独卸，或先确认有其他安装方式；恢复靠本应用的恢复功能，别把本应用也卸了。
- 私密空间卸了数据可能无法访问；系统安全组件/MiTrustService 可能影响支付安全校验。
- 运营商遥测三件套（SystemHelper/AutoRegistration/RegService）个别机型卸载后出现流量变卡、卡不识别，恢复后正常，建议逐个处理、重启验证。
- 都是 `--user 0` 卸载，个别组件卸后系统可能异常，恢复后建议重启。
- 未在所有机型实测，首次使用建议先勾一两个低风险的试。

## 构建

需要 JDK 17 与 Android SDK（build-tools 34.0.0、platform android-34）。把它们放到项目根目录的 `jdk/` 与 `sdk/` 下（或自行修改 `build.sh` 里的路径），然后：

```bash
./build.sh
```

脚本用 aapt2 编译资源、javac 编译源码、d8 转 dex、zipalign + apksigner 以 debug keystore 签名（首次构建自动生成 `debug.keystore`，不要提交到仓库），成品输出到 `build/hyperos-debloater.apk` 并复制到 `~/workspace/your_files/`。

注意：自构建的 APK 签名与 Releases 里的不同，覆盖安装会失败，需要先卸载旧版（收藏清单会丢，先在应用内导出备份）。

`release/hyperos-debloater.apk.b64` 是 v1.4 成品 APK 的 base64 文本，GitHub Actions 工作流（`.github/workflows/release.yml`）会在推送时把它解码并发布为 Release 资产，保证安卓能直接下载且签名与本地成品一致。
