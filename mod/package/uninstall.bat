@echo off
setlocal
cd /d "%~dp0"
set "FOUND="
for /d %%D in (*_Data) do if exist "%%D\Managed\YuhanMod.dll" set "FOUND=%%D"
if not defined FOUND goto none
cd "%FOUND%"
if not exist "RuntimeInitializeOnLoads.json.yuhanbak" goto none
if not exist "ScriptingAssemblies.json.yuhanbak" goto none
move /y "RuntimeInitializeOnLoads.json.yuhanbak" "RuntimeInitializeOnLoads.json" >nul
move /y "ScriptingAssemblies.json.yuhanbak" "ScriptingAssemblies.json" >nul
del "Managed\YuhanMod.dll" "Managed\0Harmony.dll"
del "..\Mods\Localization\en.csv"
echo [OK] Uninstalled. You can delete Mods\YuhanMod and YuhanMod_files.
goto end
:none
echo Mod is not installed here.
:end
if not "%1"=="/q" pause
