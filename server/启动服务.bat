@echo off
chcp 936 >nul
cd /d "%~dp0"

rem 优先用 Y 盘自带 JDK17，找不到就退回系统 java
set "JAVA=Y:\yu\jdk17\bin\java.exe"
if not exist "%JAVA%" set "JAVA=java"

if not exist "target\pawprint-server.jar" goto nojar

echo 正在启动爪印后端（端口 8090），看到 Tomcat started 就可以去开 App 了。
echo 关闭本窗口 = 关闭后端。
echo.
"%JAVA%" -jar "target\pawprint-server.jar"
pause
exit /b 0

:nojar
echo [错误] 没找到 target\pawprint-server.jar，请先打包。
pause
exit /b 1
