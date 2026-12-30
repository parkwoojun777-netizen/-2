using System;
using System.Collections.Generic;
using System.Linq;
using Fart;
using GuiMaker;
using HarmonyLib;
using MangaEmote;
using Narrative;
using Narrative.Village;
using Shopping;
using UnityEngine;

namespace YuhanMod
{
    /// <summary>
    /// 가게 주인 앞에서 방귀를 뀌거나 볼일을 봤을 때 벌어지는 일. 주인이 손사래를 치며 한마디 하고, 한동안 비싸게 팔고 싸게 산다.
    /// 볼일을 보면 문을 닫고 청소도 한다. 언짢은 마음은 조금씩 풀리고, 자고 일어나면 모두 풀린다.
    /// </summary>
    internal sealed class Keepers : MonoBehaviour
    {
        private sealed class Desk
        {
            public VillageShopkeeperC Who;
            public string Prompt;             // 게임이 쓰던 안내 글
            public float Level, Since, Shut;  // 언짢은 정도(%), 그것을 잰 때, 청소가 끝나는 때
            public float Now => Mathf.Max(0f, Level - (Time.time - Since) / 60f * PerMinute);
        }

        private const float Leaked = 4f, Farted = 10f, Mess = 30f, Unwashed = 10f; // 한 번에 언짢아지는 정도(%): 새어 나온 방귀, 방귀, 볼일. 씻지 않은 몸은 있는 동안만
        private const float Most = 50f, PerMinute = 2f, Cleaning = 75f, SellShare = 0.6f; // 가장 언짢을 때(%), 1분에 풀리는 정도(%), 청소하는 시간(초), 사 주는 값은 그중 얼마나 내리는지

        /// <summary>주인이 알아챘을 때. 볼일이면 true.</summary>
        public static event Action<bool> Upset;

        private static readonly List<Desk> Desks = new List<Desk>();
        private static readonly AccessTools.FieldRef<VillageShopkeeperC, VillagerLocomotionSO> Moves = AccessTools.FieldRefAccess<VillageShopkeeperC, VillagerLocomotionSO>("_loco");
        private static readonly AccessTools.FieldRef<VillageShopkeeperC, bool> CanAct = AccessTools.FieldRefAccess<VillageShopkeeperC, bool>("_hasAct");
        private static readonly AccessTools.FieldRef<VillageShopkeeperC, float> ActEnd = AccessTools.FieldRefAccess<VillageShopkeeperC, float>("_actEnd");
        private static Keepers _me;
        private static GuiShopC _panel;
        private static string _note, _said; // 가게 화면에 적어 둔 글, 화면이 열려 있을 때 주인이 한 말
        private static int _shown;          // 가게 화면이 셈에 넣은 언짢은 정도
        private static bool _quoting;       // 게임이 사 줄 값을 정하는 중인지
        private static float _last = -99f, _lastHow, _nextWord;

        public static void Install(Harmony h)
        {
            h.Patch(AccessTools.Method(typeof(FartVFXController), "Play", new[] { typeof(float[]), typeof(float), typeof(FartSkillAsset), typeof(AudioSource), typeof(Transform), typeof(Vector3), typeof(bool), typeof(bool), typeof(Vector3), typeof(bool) }),
                postfix: new HarmonyMethod(typeof(Keepers), nameof(FartPostfix)));
            h.Patch(AccessTools.Method(typeof(PlayerDefecation), "TryBegin", new[] { typeof(string).MakeByRefType() }), postfix: new HarmonyMethod(typeof(Keepers), nameof(BeginPostfix)));
            h.Patch(AccessTools.Method(typeof(ShopPricing), "GetBuyUnitPrice"), postfix: new HarmonyMethod(typeof(Keepers), nameof(BuyPostfix)));
            h.Patch(AccessTools.Method(typeof(ShopPricing), "GetSellBaseUnitPrice"), postfix: new HarmonyMethod(typeof(Keepers), nameof(SellPostfix)));
            h.Patch(AccessTools.Method(typeof(ShopPricing), "QuoteSell"), prefix: new HarmonyMethod(typeof(Keepers), nameof(QuotePrefix)), finalizer: new HarmonyMethod(typeof(Keepers), nameof(QuoteFinalizer)));
            h.Patch(AccessTools.Method(typeof(GuiShopC), "Rebuild"), postfix: new HarmonyMethod(typeof(Keepers), nameof(RebuildPostfix)));
            h.Patch(AccessTools.Method(typeof(ShopkeeperInteraction), "Interact"), prefix: new HarmonyMethod(typeof(Keepers), nameof(InteractPrefix)));
            World.Opened += () => new GameObject("YuhanMod.Keepers").AddComponent<Keepers>();
            WorldClock.OnSkipped += (from, to) => { if (to - from > 3600) Forget(); };
        }

        private void Awake()
        {
            Forget();
            _me = this;
        }

        private void OnDestroy()
        {
            Forget();
            if (_me == this) _me = null;
        }

        private void Update()
        {
            foreach (Desk d in Desks)
                if (d.Shut > 0f && Time.time >= d.Shut) Open(d);
            if (Bubble.Answering && World.ScreenBusy) Bubble.Hush();
            // 가게 화면을 열어 둔 동안 마음이 풀리면 값도 다시 적는다
            if (_panel != null && _panel.IsOpen && _shown != Percent(_panel.OpenShopId)) _panel.Rebuild();
        }

        private static void Forget()
        {
            foreach (Desk d in Desks) Open(d);
            Desks.Clear();
            _last = -99f;
            _nextWord = 0f;
            _said = null;
        }

        private static void Open(Desk d)
        {
            if (d.Shut > 0f && d.Who != null) d.Who.interactPrompt = d.Prompt;
            d.Shut = 0f;
        }

        // ── 값 ───────────────────────────────────────────────
        /// <summary>그 가게가 지금 몇 % 비싸게 파는지.</summary>
        public static int Percent(string shop)
        {
            if (_me == null || string.IsNullOrEmpty(shop)) return 0;
            Desk d = Desks.Find(x => x.Who != null && x.Who.shopId == shop);
            return Mathf.CeilToInt((d != null ? d.Now : 0f) + (Accident.Dirty ? Unwashed * Extras.ShopManners : 0f) - 0.01f);
        }

        /// <summary>
        /// 물건은 한 개씩 사므로 우수리를 올려야 값싼 물건도 비싸진다. 게임은 사 줄 값이 파는 값을 넘지 않게 하려고도 이 값을 묻는데,
        /// 그때 올려서 알려 주면 오히려 더 비싸게 사 주게 되므로 사 주는 값처럼 내린다.
        /// </summary>
        private static void BuyPostfix(ShopDefinitionSO def, ref float __result)
        {
            int up = def != null && __result > 0f ? Percent(def.shopId) : 0;
            if (up > 0) __result = _quoting ? __result * (1f - Less(up) / 100f) : Mathf.Ceil(__result * (100 + up) / 100f - 0.001f);
        }

        private static void QuotePrefix() => _quoting = true;
        private static void QuoteFinalizer() => _quoting = false;

        /// <summary>팔 때는 한 무더기씩 셈하므로 우수리를 그대로 둔다.</summary>
        private static void SellPostfix(ShopDefinitionSO def, ref float __result)
        {
            int up = def != null && __result > 0f ? Percent(def.shopId) : 0;
            if (up > 0) __result = Mathf.Max(1f, __result * (1f - Less(up) / 100f));
        }

        private static int Less(int up) => Mathf.Min(90, Mathf.RoundToInt(up * SellShare));

        /// <summary>요리만 사들이는 주점처럼 파는 물건이 없는 가게인지.</summary>
        private static bool OnlyBuys(string shop)
        {
            ShopDefinitionSO def = ShopRuntime.Instance != null ? ShopRuntime.Instance.GetDefinition(shop) : null;
            return def != null && def.entries.All(e => e == null || !e.playerCanBuy);
        }

        // ── 가게 화면 ─────────────────────────────────────────
        /// <summary>맨 아랫줄에 값이 달라진 까닭을 적는다. 사고판 결과가 적혀 있으면 그대로 둔다.</summary>
        private static void RebuildPostfix(GuiShopC __instance)
        {
            string shop = __instance.OpenShopId;
            if (shop == null || __instance.statusText == null) return;
            _panel = __instance;
            _shown = Percent(shop);
            string now = __instance.statusText.text;
            if (!string.IsNullOrEmpty(now) && now != _note) return;
            _note = Note(shop);
            if (_note != now) __instance.statusText.text = _note;
        }

        private static string Note(string shop)
        {
            if (_shown == 0) return "";
            Desk d = Desks.Find(x => x.Who != null && x.Who.shopId == shop);
            string why = _said ?? (d != null && d.Now > 0f ? "냄새 때문에 가게 주인의 기분이 상했습니다." : "몸이 찝찝한 채로 와서 주인이 언짢아합니다.");
            return why + " (" + (OnlyBuys(shop) ? "" : "사는 값 +" + _shown + "%, ") + "파는 값 -" + Less(_shown) + "%)";
        }

        /// <summary>청소하는 동안에는 문을 열어 주지 않는다.</summary>
        private static bool InteractPrefix(VillageShopkeeperC k)
        {
            _said = null;
            Desk d = Desks.Find(x => x.Who == k);
            if (d == null || d.Shut <= Time.time || ShopkeeperInteraction.OpenBy == k) return true;
            Speak(k, "가게 주인이 청소하고 있을 때");
            return false;
        }

        // ── 알아채기 ──────────────────────────────────────────
        /// <summary>방귀 소리가 정말로 났을 때만 불린다.</summary>
        private static void FartPostfix(FartVFXController __instance, FartSkillAsset asset)
        {
            PlayerGutSystem me = PlayerGutSystem.Player;
            if (_me == null || me == null || !__instance.transform.IsChildOf(me.transform)) return;
            PlayerDefecation poop = me.GetComponent<PlayerDefecation>();
            if (poop != null && poop.IsDefecating) return; // 볼일을 볼 때 이미 셈했다
            if (HoldUrge.IsLeak(asset)) Smell(me, Leaked, 3.5f);
            else Smell(me, Farted, 6f);
        }

        private static void BeginPostfix(PlayerDefecation __instance, bool __result)
        {
            PlayerGutSystem me = PlayerGutSystem.Player;
            if (__result && me != null && __instance.gameObject == me.gameObject) Smell(me, Mess, 8f);
        }

        private static void Smell(PlayerGutSystem me, float how, float reach)
        {
            // 이야기가 시켜서 한 일로는 벌을 받지 않는다
            if (_me == null || HoldUrge.InTutorial || StoryGate.CinematicActive || StoryGate.DialogueOpen || NarrativeDirector.IsBusy) return;
            Vector3 at = me.transform.position;
            List<VillageShopkeeperC> who = ShopkeeperInteraction.All.Where(k => k != null && k.isActiveAndEnabled && Notices(k, at, reach))
                .OrderBy(k => (ShopkeeperInteraction.PointOf(k) - at).sqrMagnitude).ToList();
            if (who.Count == 0) return;
            float add = Time.time - _last < 3f ? how - _lastHow : how; // 이어서 난 소리는 한 번으로 치고, 더 큰 일이면 그만큼만 더한다
            if (add <= 0f) return;
            _last = Time.time;
            _lastHow = how;

            bool mess = how == Mess, open = _panel != null && _panel.IsOpen;
            foreach (VillageShopkeeperC k in who)
            {
                Desk d = Desks.Find(x => x.Who == k);
                if (d == null) Desks.Add(d = new Desk { Who = k, Prompt = k.interactPrompt });
                d.Level = Mathf.Min(d.Now + add * Extras.ShopManners, Most * Mathf.Max(1f, Extras.ShopManners));
                d.Since = Time.time;
                Wave(k);
                MangaEmotePlayer face = MangaEmotePlayer.For(k.gameObject);
                if (face != null) face.Play(mess ? EmoteKind.Shock : how == Leaked ? EmoteKind.Question : EmoteKind.Anger);
                if (!mess) continue;
                d.Shut = Time.time + Cleaning;
                k.interactPrompt = "청소 중";
            }
            if (mess && ShopkeeperInteraction.CloseAnyOpen()) open = false;

            string what = mess ? "가게 주인이 볼일을 보는 것을 보았을 때" : "가게 주인이 방귀 냄새를 맡았을 때";
            if (open)
            {
                string s = Lines.Pick(what);
                _said = s != null ? "\"" + s + "\"" : null;
                _panel.statusText.text = "";
                _panel.Rebuild();
            }
            else
            {
                List<string> shops = who.Select(k => k.shopId).Where(s => !string.IsNullOrEmpty(s)).ToList();
                string sells = shops.Find(s => !OnlyBuys(s));
                if (sells != null) HeadText.Show("가게 물건값이 올랐다! (+" + Percent(sells) + "%)", 2.5f);
                else if (shops.Count > 0) HeadText.Show("주점이 값을 깎는다! (-" + Less(Percent(shops[0])) + "%)", 2.5f);
                if (mess || Time.time >= _nextWord) Speak(who[0], what);
            }
            if (Upset != null) Upset(mess);
        }

        /// <summary>계산대 앞이면 기둥에 가려도 알아채고, 그보다 멀면 벽 너머의 일은 모른다.</summary>
        private static bool Notices(VillageShopkeeperC k, Vector3 at, float reach)
        {
            Vector3 desk = ShopkeeperInteraction.PointOf(k) + (k.interactAnchor == null ? k.transform.forward : Vector3.zero), way = at - desk;
            float far = new Vector2(way.x, way.z).magnitude;
            if (Mathf.Abs(way.y) > 1.5f || far > reach) return false;
            return far < 2.5f || Physics.RaycastAll(desk + Vector3.up * 1.2f, way, way.magnitude, ~0, QueryTriggerInteraction.Ignore).All(x => x.collider.GetComponentInParent<StatusC>() != null);
        }

        /// <summary>마을 사람이 냄새를 맡았을 때 손으로 부치는, 게임에 원래 있는 동작이다. 끝나면 게임이 원래 자세로 되돌린다.</summary>
        private static void Wave(VillageShopkeeperC k)
        {
            VillagerLocomotionSO moves = Moves(k);
            VillagerLocomotionSO.ActGroup g = moves != null && CanAct(k) && k.actEvery > 0f ? moves.Group("嫌臭") : null;
            if (g == null || g.ids.Length == 0) return;
            Animator body = k.GetComponent<Animator>();
            if (body.GetInteger(moves.actParam) == g.ids[0]) return;
            body.SetInteger(moves.actParam, g.ids[0]);
            ActEnd(k) = Time.time + (g.seconds.Length > 0 ? g.seconds[0] : 2.5f);
        }

        private static void Speak(VillageShopkeeperC k, string when)
        {
            string s = Lines.Pick(when);
            if (s == null) return;
            Bubble.Answer(s, k.transform);
            _nextWord = Time.time + 8f;
        }
    }
}
