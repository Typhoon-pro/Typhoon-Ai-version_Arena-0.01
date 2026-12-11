@rem Typhoon Gradle wrapper launcher (Windows).
@rem See gradlew for why the wrapper jar is generated rather than committed.
@echo off
setlocal
set DIR=%~dp0
if exist "%DIR%gradle\wrapper\gradle-wrapper.jar" (
  java -classpath "%DIR%gradle\wrapper\gradle-wrapper.jar" org.gradle.wrapper.GradleWrapperMain %*
  exit /b %ERRORLEVEL%
)
where gradle >nul 2>nul
if %ERRORLEVEL% equ 0 (
  echo gradle-wrapper.jar is missing; using the system Gradle. 1>&2
  gradle %*
  exit /b %ERRORLEVEL%
)
echo Gradle wrapper is not bootstrapped yet. Run: gradle wrapper --gradle-version 8.9 1>&2
exit /b 1
