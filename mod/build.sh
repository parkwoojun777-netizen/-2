#!/bin/bash
# 사용법: build.sh <게임 폴더> <0Harmony.dll (net472)> <출력 폴더>
set -e
here=$(cd "$(dirname "$0")" && pwd); managed=$(ls -d "$1"/*_Data/Managed)
dotnet build "$here/src/YuhanMod.csproj" -c Release -v q --nologo -o "$3" \
  -p:BaseIntermediateOutputPath="$3/obj/" -p:GameManaged="$managed" -p:HarmonyDll="$2"
