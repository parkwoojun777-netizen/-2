using System;
using Cooking;
using Growth;
using HarmonyLib;
using UnityEngine;

namespace YuhanMod
{
    /// <summary>
    /// 끝까지 참다가 실수했을 때의 벌칙 "찝찝함". 한동안 걸음이 느려지고 공격이 약해지며, 가게에서도 값을 더 받는다.
    /// 화장실에서 씻거나, 자고 일어나거나, 시간이 지나면 낫는다.
    /// </summary>
    internal static class Accident
    {
        private const string Source = "YuhanMod.찝찝함";
        private const StatusEffectKind Kind = (StatusEffectKind)900; // 게임이 쓰지 않는 번호. 100부터는 숫자 없이 이름만 있는 상태다
        private const float Less = 15f; // 걸음과 공격이 줄어드는 정도(%)

        public static event Action Happened;

        private static StatusEffectDefSO _look;

        public static void Install(Harmony h)
        {
            // 여기까지는 벌칙을 꺼 두어도 켠다. 붙은 채로 저장한 것을 불러올 수 있다
            h.Patch(AccessTools.Method(typeof(StatusEffectsC), "ResolveDef"), postfix: new HarmonyMethod(typeof(Accident), nameof(LookPostfix)));
            h.Patch(AccessTools.Method(typeof(StatusC), "CalculateStatus"), postfix: new HarmonyMethod(typeof(Accident), nameof(StrengthPostfix)));
            WorldClock.OnSkipped += (from, to) => { if (to - from > 3600) Wash(); };
            if (Extras.Accident > 0f)
                h.Patch(AccessTools.Method(typeof(PlayerDefecation), "Stop"), prefix: new HarmonyMethod(typeof(Accident), nameof(StopPrefix)), postfix: new HarmonyMethod(typeof(Accident), nameof(StopPostfix)));
        }

        /// <summary>실수하고 아직 씻지 않았는지.</summary>
        public static bool Dirty => PlayerGutSystem.Player != null && StatusEffects.Has(PlayerGutSystem.Player.gameObject, Kind);

        public static void Wash()
        {
            StatusEffectsC on = PlayerGutSystem.Player != null ? StatusEffects.Of(PlayerGutSystem.Player.gameObject) : null;
            if (on != null) on.RemoveSource(Source);
        }

        /// <summary>게임이 끝내면서 "강제로 시작했다"는 표시를 지우므로 그 전에 봐 둔다.</summary>
        private static void StopPrefix(PlayerDefecation __instance, out bool __state)
        {
            PlayerGutSystem me = PlayerGutSystem.Player;
            __state = __instance.IsDefecating && __instance.ForcedSession && __instance.BloatingProduced > 0f && me != null && __instance.gameObject == me.gameObject && !HoldUrge.InTutorial;
        }

        private static void StopPostfix(PlayerDefecation __instance, bool __state)
        {
            StatusC st = __state ? PlayerGutSystem.Player.status : null;
            if (!__state || (st != null && st.dead)) return;
            StatusEffectsC on = StatusEffects.Ensure(__instance.gameObject);
            float seconds = Extras.Accident * 60f;
            // 표시와 숫자의 출처가 같으면 게임이 하나의 아이콘으로 묶어 보여 준다
            on.Apply(new StatusEffectSpec(Kind, BuffValueMode.固定值, 1f, seconds), Source);
            foreach (StatusEffectKind k in new[] { StatusEffectKind.移动速度, StatusEffectKind.攻击力, StatusEffectKind.放屁伤害 })
                on.Apply(new StatusEffectSpec(k, BuffValueMode.百分比, -Less, seconds), Source);
            HeadText.Show(Extras.Toilet != 0f ? "찝찝해졌다… 화장실에서 씻자!" : "찝찝해졌다…", 3f);
            if (Happened != null) Happened();
        }

        /// <summary>게임의 "공격력" 상태는 스탯으로 올린 몫만 줄이므로, 무기의 몫도 같은 만큼 줄인다. 능력치가 바뀔 때만 불린다.</summary>
        private static void StrengthPostfix(StatusC __instance)
        {
            if (__instance.weaponAtk > 0 && __instance == PlayerRuntimeHub.Status && Dirty) __instance.addAtk -= Mathf.RoundToInt(__instance.weaponAtk * Less / 100f);
        }

        /// <summary>새로 붙을 때와 저장을 불러올 때 게임이 상태의 이름과 그림을 여기서 찾는다.</summary>
        private static void LookPostfix(StatusEffectKind kind, ref StatusEffectDefSO __result)
        {
            if (kind != Kind) return;
            if (_look == null)
            {
                _look = ScriptableObject.CreateInstance<StatusEffectDefSO>();
                _look.name = "YuhanMod_찝찝함";
                _look.hideFlags = HideFlags.HideAndDontSave;
                _look.kind = Kind;
                _look.isDebuff = true;
                _look.displayName = Crops.Text("찝찝함");
                _look.description = Crops.Text("참다가 실수해서 몸이 찝찝합니다." + (Extras.ShopManners > 0f ? " 가게에서도 값을 더 받습니다." : "")
                    + "\n" + (Extras.Toilet != 0f ? "화장실에서 씻거나 " : "") + "자고 일어나면 바로 낫습니다.");
                _look.icon = Art.Icon(Art.Picture("status.png", true), 0, 1);
            }
            __result = _look;
        }
    }
}
