# LuLink Android 0.1.3 · iOS 0.1.2 · 双端实验版

面向自有 K100PM（Android 17，已安装 KernelSU 或 Magisk）和 iPhone（iOS 17 以上，支持 VisionKit 实时扫码）。安卓使用 Java 17，compile/target SDK 36。尚无双机测试记录。以安卓端主动开启的会话为边界，无开机自启，不开放 ADB 或通用命令接口。

## 连接

1. 在可信、设备间互通的 Wi-Fi 下使用。安卓端安装 APK，点「开启局域网控制」，允许通知后自动继续。提示等待 iPhone 后点「显示或隐藏配对码」。
2. 在 iPhone 上打开签名后的应用，选流畅或高清，扫码，允许相机和本地网络访问。安卓首次出现 Root 请求时核对应用并授权。等待上限约 40 秒。请勿拍摄、转发二维码。
3. 安卓画面出现后试用主页、滑动、旋转和返回。底部太阳菜单可关闭或点亮实体屏幕。先在手边测试亮屏恢复，异常时使用实体电源键。受保护页面可能黑屏。断线时程序尝试点亮屏幕，无法保证异常退出时恢复。系统锁屏仍需正常验证。
4. iPhone 进入后台主动断开。安卓服务仍运行时，在同一 IP 上点「连接设备」即可复用凭据。网络意外断开最多重试两次。安卓通知可停止服务，重启手机后需手动开启。
5. 安卓「撤销全部配对并停止」使旧码失效，重新开启后生成新密钥。iPhone 的移除操作只清理本机。仅保存一个安卓地址，未实现自动发现。IP 改变后停止并重启安卓服务，再扫码。

## 信任与限制

仅限 Wi-Fi 私有 IPv4 同子网，TCP 48217。访客网络、VPN、热点隔离可能导致连接失败。安卓使用 AndroidKeyStore 自签证书，iPhone 按二维码固定证书 SHA-256 并在 TLS 内提交 32 字节随机共享密钥。iPhone 存入本机钥匙串，安卓存入应用私有偏好，禁用备份。二维码是可复用的授权凭据，任何持码者均可连接，无逐台撤销。只允许一条活动连接。不要暴露公网。仅在确认来源和风险后授予 Root 权限。

使用 scrcpy 5.1 反向本地套接字，仅接受 scrcpy 的 Shell 或 Root 身份，并验证双通道进程一致。H.264，长边上限 1280/1920，目标 30/60 fps，码率 3.5/8 Mbps。单指、导航键和显示电源控制。不含音频、键盘、文件、剪贴板、多指或设备列表。未实测厂商 SELinux、后台保活、编码器及显示电源行为。遇到等待重连，先查 Root 管理器授权记录、网络和省电限制。无需关闭系统安全机制。

## 构建

仓库根目录应直接包含 project.yml、android、ios 和隐藏的 .github/workflows/build.yml。推送或手动触发 LuLink 工作流，从 Artifacts 下载。双端工作流已在 GitHub 构建通过。

- iOS 在 macOS 上安装 Xcode 和 XcodeGen，运行 xcodegen generate 后打开 LuLink.xcodeproj，选择自己的签名团队并修改 Bundle ID 即可构建。工作流输出 LuLink-unsigned.ipa，需用自己的证书或 SideStore 签名。已通过 Xcode 编译，未进行真机联调。
- 安卓使用 Linux x86_64、Java 21、curl、zip、unzip 和 Python 3，运行 bash android/build.sh。工具下载后按 hashes 校验。构建会跑 8 项控制协议测试，生成并验证测试签名 APK。签名文件在 android/build/debug.p12，勿上传。不同临时环境的签名不同，无法直接覆盖安装。卸载会清除配对数据。
- 首测顺序为扫码、Root 授权、首帧、四角点击、旋转、长按滑动、熄屏和恢复、断网重连、撤销后拒绝旧凭据。请在非敏感页面测试。

## 第三方

- Genymobile scrcpy-server 5.1 原版 https://github.com/Genymobile/scrcpy/releases/tag/v5.1 ，构建时下载并校验，保存到 android/src/main/assets/server.jar。
- ZXing Core 3.5.3 https://github.com/zxing/zxing ，构建时下载用于二维码生成。
- 两者均使用 Apache License 2.0，见 LICENSE-Apache-2.0。

## Android 0.1.1

启动失败时自动退出前台服务，可直接重试。支持默认网络非 Wi-Fi 时查找可用的物理 Wi-Fi。证书直接使用 AndroidKeyStore 密钥，EC 初始化失败时尝试 RSA。若仍未出现二维码，复制「连接诊断」并反馈，不要发送配对码。安卓端仅调整界面和启动过程，沿用原 iOS 0.1.0 协议。未在澎湃 OS 真机验证。

## 0.1.2
升级后请重新扫码。安卓端使用新的 AndroidKeyStore EC 身份，支持 TLS 所需的预摘要签名，启用 TLS 1.2，并在本机回环地址验证证书固定与真实握手。iOS 端保留 SHA-256 证书固定，分阶段显示错误。画质字节 2/3 表示支持 AUTH 确认，旧客户端 0/1 无此前缀。请在两端同时升级后测试。

## Android 0.1.3
适配 scrcpy 5.1 在打开本机套接字前切换到 Shell 身份的行为。视频和控制连接须来自同一进程。安卓连接诊断中保留最近一次断开阶段及投屏错误摘要。iOS 继续使用 0.1.2，证书和协议不变。
