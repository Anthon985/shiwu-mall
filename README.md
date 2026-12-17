# 拾物网上商城 v1.7

拾物是课程设计项目，由 Java 原生 Android 买家端、React 商家工作台和 Java / SQLite 服务组成。支持商品浏览与筛选、购物车、订单发货与签收、售后消息及工作台数据分析。

## 本地运行

在 Windows 安装 JDK 17，并把 `JAVA_HOME` 设为该 JDK 的目录。在项目根目录执行 `.\start-server.ps1`，然后在电脑浏览器打开 `http://127.0.0.1:8787/`。首次启动会在 `data/shiwu.db` 创建演示数据。服务默认绑定本机回环地址。

买家演示账号为 `lin_demo`，初始密码为 `lin2026`。平台工作台演示账号为 `admin`，初始密码为 `admin2026`。这些账号仅供新建本地演示库使用。公开试用前请启用下文的公网访问保护。

## Android

在 Android Studio 安装 Android SDK 35 和 Build Tools 35.0.0，打开项目并生成本机 `local.properties`。项目使用 Gradle Wrapper。运行 `.\build-android.ps1 -Target Emulator` 生成模拟器 APK，Android 模拟器通过 `10.0.2.2:8787` 访问电脑服务。

配置高德定位时，在本机环境变量或 `local.properties` 中设置自己的 `AMAP_ANDROID_KEY`，并按控制台要求绑定应用包名和签名。Android 构建会从 Maven Central 获取高德依赖。

## 工作台构建和回归

在 `frontend/` 中依次运行 `npm ci`、`npm run typecheck` 和 `npm run build`，产物写入 `web/assets/workspace/`。项目根目录下的 `.\test-server.ps1` 使用隔离数据库运行服务端回归。

## 受控公网试用

运行 `.\start-server.ps1 -Public`，电脑工作台在 `127.0.0.1:8787`，受访问码保护的入口在 `127.0.0.1:8797`。首次启用会备份数据库、轮换演示密码，并在 `data/shiwu-public.properties` 保存本机凭据。电脑和移动端共用数据库。请让 HTTPS 代理只转发到受保护的入口 8797。

使用自己的 HTTPS 域名构建公网 APK。例如 `.\build-android.ps1 -Target Public -Api https://shop.example.com/api/`。在受邀手机上输入访问码后即可注册。工作台管理员账号由维护者保管。此模式面向受控试用。

现有公网环境可用管理员 PowerShell 执行 `.\manage-public.ps1 -Action Install` 注册开机和每日备份任务。`.\manage-public.ps1 -Action Backup` 可以手动生成通过 SQLite 完整性校验的快照。备份与日志分别位于 `data/backups/` 和 `data/logs/`。

## 第三方素材

工作台与 Android 保留项目内第三方许可文件，包括 BoardUI、Bootstrap Icons、Lucide、DM Sans 和 GeoNames。商品示例照片采用 Unsplash 素材。
