using System;
using System.IO;
using HarmonyLib;
using UnityEngine;

namespace YuhanMod
{
    /// <summary>게임의 RuntimeInitializeOnLoads.json 에 등록되어 첫 씬 로드 전에 호출된다.</summary>
    public static class Entry
    {
        public static string Root;
        private static bool _done;

        public static void Init()
        {
            if (_done) return;
            _done = true;
            Root = Path.Combine(Directory.GetParent(Application.dataPath).FullName, "Mods");
            Harmony harmony = new Harmony("yuhan.korean.holdgas");
            // 한쪽이 실패해도 다른 기능과 게임은 계속 돌아가게 분리한다.
            Try("한글 패치", () => Korean.Install(harmony));
            Try("가스 참기", () => HoldGas.Install(harmony));
        }

        private static void Try(string name, Action a)
        {
            try { a(); Debug.Log("[YuhanMod] " + name + " 적용됨"); }
            catch (Exception e) { Debug.LogError("[YuhanMod] " + name + " 실패: " + e); }
        }
    }
}
