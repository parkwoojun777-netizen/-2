using System;
using System.Reflection;
using HarmonyLib;
using UnityEngine;

namespace YuhanMod
{
    /// <summary>첫 씬이 뜨기 전에 한 번 불려 기능을 켠다.</summary>
    public static class Entry
    {
        private static bool _done;

        public static void Init()
        {
            if (_done) return;
            _done = true;
            // 따로 설치하던 예전 모드(YuhanMod.dll)가 남아 있으면 그쪽은 시작하지 않게 한다
            // (GetName()은 게임 폴더 이름에 윈도우 언어로 못 적는 글자가 있으면 예외를 내므로 쓰지 않는다)
            foreach (Assembly a in AppDomain.CurrentDomain.GetAssemblies())
                if (a.FullName.StartsWith("YuhanMod,", StringComparison.Ordinal))
                    a.GetType("YuhanMod.Entry").GetField("_done", BindingFlags.NonPublic | BindingFlags.Static).SetValue(null, true);

            Harmony harmony = new Harmony("yuhan.korean.holdgas");
            // 한쪽이 실패해도 다른 기능과 게임은 계속 돌아가게 분리한다.
            Try("한글 패치", () => Korean.Install(harmony));
            Try("참기", () => HoldUrge.Install(harmony));
            Try("농사", () => Farm.Install(harmony));
            Try("추가 기능 준비", () => { Extras.Load(); World.Install(); });
            if (Extras.NewCrops != 0f) Try("새 작물과 요리", () => { Crops.Install(harmony); Dishes.Install(harmony); SeedBox.Install(); });
            if (Extras.RawEat != 0f) Try("생으로 먹기", () => Eat.Install(harmony));
            if (Extras.Toilet != 0f) Try("화장실", Privy.Install);
            if (Extras.Monsters != 0f) Try("몬스터", () => Monsters.Install(harmony));
            Try("실수의 벌칙", () => Accident.Install(harmony));
            if (Extras.ShopManners != 0f) Try("가게 예절", () => Keepers.Install(harmony));
            if (Extras.Lines != 0f) Try("대사", () => Lines.Install(harmony));
        }

        private static void Try(string name, Action a)
        {
            try { a(); Debug.Log("[YuhanMod] " + name + " 적용됨"); }
            catch (Exception e) { Debug.LogError("[YuhanMod] " + name + " 실패: " + e); }
        }
    }
}
