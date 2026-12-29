using System.Collections.Generic;
using System.Reflection;
using System.Reflection.Emit;
using Growth;
using HarmonyLib;
using Locomotion;
using UnityEngine;

namespace YuhanMod
{
    /// <summary>
    /// 종종걸음. 걷기·달리기 애니메이션의 보폭을 Stride 배로 줄이고 그만큼 빨리 재생한다.
    /// 나아가는 속도와 땅을 딛는 발의 속도가 함께 맞으므로 발이 미끄러지지 않는다. 발 위치는 HoldPose 가 줄인다.
    /// </summary>
    public static class HoldGait
    {
        /// <summary>보폭 비율. 1 = 원래 걸음.</summary>
        public static float Stride = 1f;

        /// <summary>이동 속도 비율. 1 = 원래 속도. 저장되는 상태 효과를 쓰지 않아 세이브에 남지 않는다.</summary>
        public static float Speed = 1f;

        /// <summary>게임이 바뀌어 이동 코드를 못 고쳤으면 false. 그때는 보폭을 건드리지 않는다.</summary>
        public static bool Works { get; private set; }

        private static readonly MethodInfo _delta = AccessTools.PropertyGetter(typeof(Animator), "deltaPosition");

        public static void Install(Harmony h)
        {
            h.Patch(AccessTools.Method(typeof(StatusEffects), "Evaluate"), postfix: new HarmonyMethod(typeof(HoldGait), nameof(SpeedPostfix)));
            h.Patch(AccessTools.Method(typeof(LocomotionV2State), "TryApplyRootMotion"), transpiler: new HarmonyMethod(typeof(HoldGait), nameof(RootMotion)));
            h.Patch(AccessTools.Method(typeof(LocomotionV2State), "Calibrate"),
                prefix: new HarmonyMethod(typeof(HoldGait), nameof(CalibratePrefix)), postfix: new HarmonyMethod(typeof(HoldGait), nameof(CalibratePostfix)));
            h.Patch(AccessTools.Method(typeof(LocomotionAnimDriver), "SetLoopGait"), prefix: new HarmonyMethod(typeof(HoldGait), nameof(RatePrefix)));
        }

        private static bool Mine(LocomotionV2State s) => HoldUrge.Instance != null && HoldUrge.Instance.Loco == s;

        private static void SpeedPostfix(GameObject go, StatusEffectKind kind, ref float __result)
        {
            HoldUrge h = HoldUrge.Instance;
            if (kind == StatusEffectKind.移动速度 && Speed != 1f && h != null && h.Gut != null && go == h.Gut.gameObject) __result *= Speed;
        }

        private static void RatePrefix(LocomotionAnimDriver __instance, ref float rate)
        {
            HoldUrge h = HoldUrge.Instance;
            if (Stride < 1f && h != null && h.Actor != null && h.Actor.driver == __instance) rate /= Stride;
        }

        private static IEnumerable<CodeInstruction> RootMotion(IEnumerable<CodeInstruction> code)
        {
            foreach (CodeInstruction c in code)
            {
                if (!c.Calls(_delta)) { yield return c; continue; }
                Works = true;
                yield return new CodeInstruction(OpCodes.Call, AccessTools.Method(typeof(HoldGait), nameof(Delta))) { labels = c.labels, blocks = c.blocks };
            }
        }

        private static Vector3 Delta(Animator a)
        {
            HoldUrge h = HoldUrge.Instance;
            return Stride < 1f && h != null && h.Gut != null && a.gameObject == h.Gut.gameObject ? a.deltaPosition * Stride : a.deltaPosition;
        }

        // 게임은 "재생 속도에 비해 실제로 얼마나 나아갔는지"를 배워 두므로, 줄인 보폭을 배우지 않게 원래 값으로 보여 준다
        private static void CalibratePrefix(LocomotionV2State __instance, ref float ____rootSpeed)
        {
            if (Stride < 1f && Mine(__instance)) ____rootSpeed /= Stride;
        }

        private static void CalibratePostfix(LocomotionV2State __instance, ref float ____rootSpeed)
        {
            if (Stride < 1f && Mine(__instance)) ____rootSpeed *= Stride;
        }
    }
}
