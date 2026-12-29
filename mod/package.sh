#!/bin/bash
# 사용법: package.sh <모드가 없는 게임 폴더> <0Harmony.dll> <Jua-Regular.ttf와 OFL.txt 폴더> <출력 zip>
set -e
here=$(cd "$(dirname "$0")" && pwd); data=$(ls -d "$1"/*_Data); tmp=$(mktemp -d); p=$tmp/p
"$here/build.sh" "$1" "$2" "$tmp/out" >&2
mkdir -p $p/Mods/{Localization,YuhanMod} $p/YuhanMod_files/{Managed,original,patched}
cp "$here"/package/{install.bat,uninstall.bat,README_KO.txt} $p/
cp "$here/lang/ko_ui.csv" $p/Mods/Localization/en.csv
cp "$here"/lang/ko_*.tsv "$here/HoldGas.ini" "$here/package/Harmony-LICENSE.txt" "$3"/{Jua-Regular.ttf,OFL.txt} $p/Mods/YuhanMod/
cp "$tmp/out/YuhanMod.dll" "$2" $p/YuhanMod_files/Managed/
cp "$data"/{ScriptingAssemblies,RuntimeInitializeOnLoads}.json $p/YuhanMod_files/original/
python3 "$here/inject.py" "$data" $p/YuhanMod_files/patched
zip=$(realpath -m "$4"); rm -f "$zip"; (cd $p && python3 -c "import shutil,sys;shutil.make_archive(sys.argv[1][:-4],'zip','.')" "$zip")
rm -rf "$tmp"
