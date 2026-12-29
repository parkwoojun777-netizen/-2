@echo off
setlocal
cd /d "%~dp0"
set "FOUND="
set "BAD="
for /d %%D in (*_Data) do if exist "%%D\Managed\Assembly-CSharp.dll" set "FOUND=%%D"
if not defined FOUND goto nogame
if not exist "YuhanMod_files\Managed\YuhanMod.dll" goto nofiles
cd "%FOUND%"
if exist "RuntimeInitializeOnLoads.json.yuhanbak" goto copyfiles
for %%N in (RuntimeInitializeOnLoads ScriptingAssemblies) do (
  for %%A in (%%N.json) do for %%B in (..\YuhanMod_files\original\%%N.json) do if not "%%~zA"=="%%~zB" set "BAD=1"
)
if defined BAD goto badver
fc /b "RuntimeInitializeOnLoads.json" "..\YuhanMod_files\original\RuntimeInitializeOnLoads.json" >nul
if errorlevel 1 goto badver
fc /b "ScriptingAssemblies.json" "..\YuhanMod_files\original\ScriptingAssemblies.json" >nul
if errorlevel 1 goto badver
copy /y "RuntimeInitializeOnLoads.json" "RuntimeInitializeOnLoads.json.yuhanbak" >nul
if errorlevel 1 goto failed
copy /y "ScriptingAssemblies.json" "ScriptingAssemblies.json.yuhanbak" >nul
if errorlevel 1 goto failed
:copyfiles
copy /y "..\YuhanMod_files\Managed\*.dll" "Managed\" >nul
if errorlevel 1 goto failed
copy /y "..\YuhanMod_files\patched\*.json" "." >nul
if errorlevel 1 goto failed
echo.
echo [OK] Installed. Start the game.
goto end
:nogame
echo [ERROR] Game folder not found. Put these files next to the game exe.
goto end
:nofiles
echo [ERROR] YuhanMod_files folder is missing. Extract the whole zip.
goto end
:badver
echo [ERROR] This game version is different. Nothing was changed.
goto end
:failed
echo [ERROR] Copy failed. Close the game and try again.
:end
if not "%1"=="/q" pause
