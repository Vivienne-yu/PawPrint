# PawPrint 爪印

宠物成长记录与健康提醒 App（Android Java + Spring Boot 后端）。

## 运行
1. 后端：进入 server 目录双击 启动服务.bat（需 JDK 17+），看到 Tomcat started on port 8090 后保持窗口运行。
2. App：用 Android Studio 打开本工程，运行 app 到模拟器（API 24+）或真机。
3. 首次使用先注册账号再登录；宠物、记录、提醒保存在本地 SQLite。

## 构建
命令行：gradlew assembleDebug
