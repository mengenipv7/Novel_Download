# 小说下载器（Android）

输入小说**目录页 URL**，自动解析目录、抓取正文、导出整本 TXT 的安卓应用。

当前版本：**v1.0.25（build 26）**，以 [version.properties](version.properties) 为准；每次发布都会同步更新本文件的「版本记录」，并推送到 GitHub。

## 功能特性

### 目录解析
- 支持多页目录自动合并（「下一页 / 查看更多章节 / 加载更多 / 展开更多」等触发词，含数字分页链接）
- 页首「最新章节」预览块与正文目录自动去重
- **按章节号升序重排**：网页把目录分页顺序打乱（如第 101-323 章排在前面、第 1-100 章排在后面）时自动纠正
- 例外：识别到**分卷重新编号**（每卷都从第 1 章重新起算、段间编号重叠）时保留网页原顺序，避免各卷章节交错

### 正文抓取
- 章节内分页全覆盖：`123_2.html` 派生式、同路径不同参数式、目录式（`123.html → 123/2.html → 123/3.html`）
- 分页边界按 URL 结构判断（不依赖标题变化），避免把分页页误判成下一章
- 分页拼接去重：重叠段（上一页后缀 = 新页前缀）截断、累积式分页（新页完整包含上一页）替换
- 固定页眉剥离：与上一页相同且长度 ≥ 30 字的整行去除，剩余内容照常保留
- 广告行 / 导航行 / 页码行 / 「本站提示」行过滤；`<script>`、`<style>` 等噪声剔除
- 软 404 防护：分页返回内容与首页高度重复时停止，避免死循环
- **脚本动态正文兜底**：站点静态页只返回「请勿开启浏览器阅读模式，否则将导致章节内容缺失」这类提示页时，改用系统 WebView 渲染（执行站点脚本）后再取正文
- GBK / UTF-8 编码自适应；移动端与桌面端 UA 自动重试

### 下载与导出
- 多线程并发抓取：**默认 8 线程**，App 首页「并发 N」按钮可在 **4 / 8 / 12 / 16** 档循环切换并记住选择；站点慢/易限流时调低，站点快且稳定时调高以缩短整本耗时
- 单次网络超时 12s、进度列表刷新节流 300ms，避免慢站点拖死线程池、高并发下频繁重绘
- 断点续传：导出时自动跳过已有正文的章节，只补抓缺失内容；单章正文缺失不清空其它章节
- 章节预览、整本导出 TXT、单章存 TXT、运行日志查看与导出、随时取消

## 使用说明

1. 在浏览器打开小说**目录页**，复制地址（形如 `https://站点/chapter/12345/` 或 `.../ml1.html`）
2. 粘贴到 App 输入框，点「解析」
3. 目录解析完成后：
   - 点击任意章节可**预览正文**（含分页合并结果）
   - 点「导出 txt」抓取整本并保存到「下载目录」（可在 App 顶部查看路径）
4. 首页右上角图标可查看**运行日志**，排障时可直接导出日志文本

## 目录结构

| 路径 | 说明 |
| --- | --- |
| `app/src/main/java/com/noveldownloader/` | App 源码 |
| `├─ MainActivity.java` | 首页：解析目录、发起下载、导出、日志入口 |
| `├─ ChapterPreviewActivity.java` | 章节正文预览、单章存 TXT |
| `├─ ChapterAdapter.java` | 章节目录列表适配器 |
| `├─ DownloadTask.java` | 多线程抓取调度、进度与取消 |
| `├─ NovelParser.java` | 解析核心：目录/分页/正文抽取与清洗（纯 Java，可离线测试） |
| `├─ WebViewRenderer.java` | 动态正文兜底：WebView 渲染后取正文 |
| `├─ FileExporter.java` | TXT 导出（含断点续传） |
| `├─ LogActivity.java` / `Logger.java` | 运行日志查看、导出与统一日志 |
| `├─ NovelResult.java` / `ChapterInfo.java` | 数据结构 |
| `parser-test/` | 解析器本地仿真测试 |
| `├─ FixtureServer.java` | 本地夹具站（site1~site17），`http://localhost:18091` |
| `├─ TestParser.java` | 断言集（目录合并、排序、分页、去重、动态正文兜底等） |
| `├─ *.html` | 真实站点离线样本与夹具页 |
| `build.ps1` | 一键构建：递增版本号 → 编译 → 输出 `builds/novel-downloader-vX.Y.Z-bN.apk` |
| `version.properties` | 版本号来源（`VERSION_CODE` / `VERSION_NAME`） |

## 构建

环境要求：**JDK 17**、Android SDK（`compileSdk 36`，`minSdk 24`）。

```powershell
powershell -ExecutionPolicy Bypass -File build.ps1
```

脚本会：递增 `version.properties` → 执行 `gradlew :app:assembleRelease` → 复制产物到 `builds/novel-downloader-vX.Y.Z-bN.apk`。

签名说明：release 构建读取 `keystore/keystore.properties` 与 `keystore/release.keystore`；两者**不入库**（见 `.gitignore`），克隆后如需自行签名请自备 keystore。`local.properties`（Android SDK 路径）同样不入库。

## 发布流程（每次更新必做）

每次代码改动并产出新版本，按固定顺序完成以下四步，缺一不可：

1. **递增版本号**：更新 [version.properties](version.properties)（`VERSION_CODE` +1、`VERSION_NAME` 末位 +1），如 `1.0.25 / 26 → 1.0.26 / 27`。
2. **同步 README**：顶部「当前版本」改为新版本号；功能特性随改动更新（并发档位、超时等参数变化）；在下方「版本记录」最上方新增该版本条目，列出改动与验证结果。
3. **构建并交付 APK**：产出 `builds/novel-downloader-vX.Y.Z-bN.apk`，用 aapt2 校验版本信息、apksigner 校验 v2 签名后以文件卡片交付。
4. **提交并推送 GitHub**：提交须包含源码改动、`README.md`、`version.properties`，然后 `git push origin main`，确认远端 HEAD 与本地一致。

> 约定：以上四步对**每一次**更新都生效，不跳过、不攒批。

## 本地解析器仿真测试

`NovelParser` 不依赖 Android，可脱离手机直接跑断言集：

```powershell
javac -encoding UTF-8 -cp parser-test\jsoup-1.18.3.jar -d parser-test\out `
  app\src\main\java\com\noveldownloader\NovelParser.java `
  app\src\main\java\com\noveldownloader\ChapterInfo.java `
  app\src\main\java\com\noveldownloader\NovelResult.java `
  app\src\main\java\com\noveldownloader\Logger.java `
  parser-test\FixtureServer.java parser-test\TestParser.java

Start-Process java -ArgumentList "-cp","parser-test\out;parser-test\jsoup-1.18.3.jar","FixtureServer"
java -cp "parser-test\out;parser-test\jsoup-1.18.3.jar" TestParser
```

注意：跑测试前先清理占用 **18091** 端口的旧夹具进程，否则新夹具不生效。

## 版本记录

### v1.0.25（build 26）
- **多线程下载提速**：并发数由写死的 3 改为可配置，默认 **8**、范围 1–16，首页新增「并发 N」按钮在 4/8/12/16 档循环切换并持久化；线程池按 `min(并发, 章节数)` 自适应
- 导出时单次网络超时由 20s 降为 **12s**，慢站点不再长时间占住线程；进度列表刷新节流到 300ms（末章必刷），降低高并发下主线程重绘开销
- WebView 动态正文兜底的脚本注入等待由 1200ms 降为 600ms
- 全量编译 0 错误、仿真断言 96/96 通过、Release 构建成功、APK v2 签名校验通过
- 同步 README：顶部版本号、功能特性、版本记录补齐 v1.0.24/v1.0.25，并固化「每次发版四步」流程

### v1.0.24（build 25）
- **修复一批 bug**：NBSP 反向替换（普通空格被换成 U+00A0 导致空白行误判为正文、导出残留不可见字符）、清空日志出现两行「日志已清空」、旋转重建后章节列表/状态/导出按钮状态全丢失、单章导出只有正文缺标题、下载任务遇 RuntimeException 时进度不递增导致界面永久卡「下载中」、章节 `content` 跨线程可见性
- 记住上次输入的目录 URL；移除死代码（`normalizeTitle`、`onError`/`onLog` 等）
- 注释化 `gradle.properties` 中硬编码的本机代理（换机器/代理未启动时不再导致依赖解析失败）；`.gitignore` 补充 `parser-test/real_*.txt`、`debug_result.txt`
- 仿真断言 96/96 与基线一致，NBSP 修复未破坏既有行为；全量编译 0 错误、Release 构建成功、APK v2 签名校验通过

### v1.0.23（build 24）
- 新增**分页链接无文字的“数字分页”识别**（biququ 等镜像站）：目录翻页链接常是只有图标、无文字、URL 形如 `/index/book/2/` 或 `?page=2` 的页码链接，原逻辑因文案匹配不到而提前结束，现按“当前页号+1”的同模板链接续抓（要求前后页成对出现，或该链接带 next/more 图标类名，避免误判）
- 新增**“查看目录”入口跟随**（zhaobiqu 等站）：书目落地页只列“最新章节”，完整目录在同站另一页，入口文案为「查看目录 / 查看全部目录 / 章节列表」等，现纳入目录翻页触发词，自动补全整本目录
- 修复**目录页夹带推荐/标签/工具栏杂链**（游人小说）：目录分组评分改为按“章节标题特征条数”选组，`/tags/` 等 255 条杂链不再压过 119 条真实章节；并按章节目录分组自动剔除推荐/标签/正序倒序切换等杂链
- 过滤站内“版权投诉/如果此书侵犯了您的权益”等公告行，不再混入正文
- 仿真测试新增站点 16（图标数字分页）、站点 17（查看目录跟随）夹具，共 96 项断言全部通过；另对 biququ（291 章）、zhaobiqu（941 章）、游人小说（323 章）三个真实站点做了端到端实测，目录完整、正文无重复

### v1.0.22（build 23）
- 修复**正文被 base64 加密塞进 `<script>` 的站点只下载到第一页且内容为空**（游人小说 yourenxsw 等 shu 模板）：静态抽取时 `<script>` 被剔除导致正文为空，现直接识别 `qsbs.bb('...')` 等调用并 base64 解密还原正文，无需走 WebView 渲染
- 修复**分页 URL 藏在 JS 变量里（无可见「下一页」链接）的站点无法翻页**（游人小说等）：静态 `<a>` 找不到分页时，扫描 `<script>` 字符串字面量（如 `var hhekgsv='/chapter/xxx/yyy_1.html'`），经同章节分页结构校验后作为下一页 URL
- 修正**脚本解密必须在 `extractText` 删除 `<script>` 之前执行**的时序问题，否则解密源被清空
- 仿真测试新增站点 13 夹具（base64 加密正文 + 脚本变量分页），共 81 项断言全部通过；另对游人小说、笔下文学两个真实站点做了回归实测，多页正文正确拼接无重复

### v1.0.20（build 21）
- 修复**回顾式分页整章重复/尾段丢失**（bixia002 等站）：新页开头逐字重复已下载内容的任意片段时剥除该前缀；上一页尾部的站内垃圾重复段一并截除，分页拼接不再出现整页重复
- 修复**含「求收藏/求推荐」的正常章节标题被导航词过滤误杀**（quanben5 实测丢失第三、六、十一章等）：导航词过滤仅限纯导航短链接
- 修复**分类导航抢占章节容器**（红袖/言情小说吧等 `dl dd` 分类块）：命名容器命中条数远少于全页章节样式链接时改用全页扫描，目录不再只剩十条分类
- 修复**目录式章节 URL（末尾斜杠）目录分组失效**：每章被误判为独立目录导致分组兜底失效、页脚杂链（客服中心等）混入章节列表
- 修复**站点编号笔误/局部错序否定分卷结构**：噪声回落限量容忍，尾部番外「第 1 章」不再被重排到卷首（斗破苍穹目录实测）
- 仿真测试新增站点 9-12 夹具（回顾分页、分类干扰、斜杠目录、编号噪声），共 77 项断言全部通过；另对 quanben5、bixia002、hongxiu、xs8、zongheng 五个真实站点做了回归实测

### v1.0.19（build 20）
- 修复**渲染站点章节只下载到第一页**：桩页面的分页链接同样由脚本注入，静态 HTML 找不到「下一页」导致循环提前结束；现改为渲染时一并取回整页 HTML，静态页找不到分页链接时从渲染后的 DOM 再识别一次
- 渲染接口升级为一次 WebView 加载同时返回正文与整页 HTML，不增加额外页面加载
- 放行纯图标分页链接（`<a rel="next">›</a>` 等无文字但带 rel/class next 语义的链接）

### v1.0.18（build 19）
- 新增**浏览器渲染兜底**：静态页只返回「阅读模式」提示页的站点（如 55小说网、策书网模板），改用 WebView 渲染执行脚本后取正文；提示语行同时加入广告过滤，不再残留
- 仅当静态正文缺失（找不到正文容器 / 正文命中提示页特征 / 短于 60 字）时才触发渲染，正常站点抓取速度不受影响

### v1.0.17（build 18）
- 修正**目录排序**：网页把目录分页顺序轮转打乱（第 101-323 章在前、第 1-100 章在后）时按章节号重排；判据为「长段后回落到第 1 章且章节号全局不重复」
- 保留分卷重新编号的原顺序（编号重叠即视为多卷），避免各卷章节交错

### v1.0.16（build 17）
- 基线版本：目录排序（按章节号升序）、正文分页边界、断点续传、日志导出等已修复问题的合集

## 相关文件

- `novel-downloader.html` + `cors-proxy.py`：早期**网页版**工具（仓库历史遗留文件，与 App 功能独立）
- 最新 APK 见 `builds/` 目录（不入库），或按上文「构建」自行打包

## 免责声明

本项目仅供个人学习与离线阅读使用，请遵守目标站点robots 与版权规定，控制访问频率，勿用于任何商业用途。
