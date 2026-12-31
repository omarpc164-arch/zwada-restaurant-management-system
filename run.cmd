@echo off
setlocal EnableExtensions DisableDelayedExpansion
pushd "%~dp0" || goto :folder
if not exist "pom.xml" goto :incomplete
if not exist "src\main\java\application\Launcher.java" goto :incomplete
if not exist "mvnw.cmd" goto :incomplete
if not exist ".mvn\wrapper\maven-wrapper.properties" goto :incomplete

rem Maven uses JAVA_HOME if set. Ignore a stale value for this process only.
if defined JAVA_HOME if not exist "%JAVA_HOME%\bin\javac.exe" set "JAVA_HOME="
if defined JAVA_HOME goto :home
where.exe javac.exe >nul 2>&1
if errorlevel 1 goto :jdk
where.exe java.exe >nul 2>&1
if errorlevel 1 goto :jdk
javac.exe -version
if errorlevel 1 goto :jdk
goto :start

:home
"%JAVA_HOME%\bin\javac.exe" -version
if errorlevel 1 goto :jdk

:start
echo Starting Zwada from source with Maven Wrapper.
echo The first run needs Internet to download Maven and project libraries.
echo Please keep this window open until you close Zwada.
call ".\mvnw.cmd" -B -ntp javafx:run
if errorlevel 1 goto :failed
popd
exit /b 0

:incomplete
echo The project is incomplete. Extract the entire source ZIP first.
echo Keep pom.xml, src, mvnw.cmd and .mvn together with run.cmd.
goto :stop

:jdk
echo A Java Development Kit is required to build from source.
echo Use a 64-bit JDK 21 or 25. Set JAVA_HOME to its folder, without the bin suffix.
echo For the packaged version, use Start-Zwada.cmd instead.
goto :stop

:failed
echo.
echo Zwada could not start. Check the error above this message.
echo Verify your JDK and the Internet connection on the first run.
echo If asking for help, share the error only and remove private details.
:stop
popd
pause
exit /b 1

:folder
echo Cannot open the project directory. Extract it to a writable folder.
pause
exit /b 1
