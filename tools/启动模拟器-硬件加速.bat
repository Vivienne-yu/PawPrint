@echo off
chcp 936 >nul
echo 正在以 RTX 3060 硬件 GPU 加速模式启动 Medium_Phone_API_37.0 模拟器...
echo 如果启动后仍卡顿，请勿勾选 Android Studio 的 Software 渲染。
echo.
start "" "Y:\yu\AndroidSdk\emulator\emulator.exe" -avd Medium_Phone_API_37.0 -gpu host -no-boot-anim
exit /b 0