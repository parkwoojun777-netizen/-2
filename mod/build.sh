#!/bin/bash
# 모드를 넣은 Unity.AI.Navigation.dll 하나를 만든다.
# 사용법: build.sh <모드가 없는 게임 폴더> <0Harmony.dll (net472)> <Jua-Regular.ttf와 OFL.txt 폴더> <출력 폴더>
set -e
here=$(cd "$(dirname "$0")" && pwd); managed=$(realpath "$1"/*_Data/Managed); harmony=$(realpath "$2"); font=$(realpath "$3")
mkdir -p "$4"; out=$(realpath "$4")
dotnet build "$here/src/YuhanMod.csproj" -c Release -v q --nologo -o "$out/mod" \
  -p:BaseIntermediateOutputPath="$out/obj/mod/" -p:GameManaged="$managed" -p:HarmonyDll="$harmony" -p:FontDir="$font"
dotnet build "$here/embed/Embed.csproj" -c Release -v q --nologo -o "$out/embed" -p:BaseIntermediateOutputPath="$out/obj/embed/"
dotnet "$out/embed/Embed.dll" "$managed/Unity.AI.Navigation.dll" "$out/mod/YuhanMod.Core.dll" "$out/Unity.AI.Navigation.dll"
