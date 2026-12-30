using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using Cooking;
using Cooking.Farming;
using FR;
using HarmonyLib;
using MangaEmote;
using Narrative;
using UnityEngine;

namespace YuhanMod
{
    /// <summary>
    /// 상황에 맞는 혼잣말. 할 말은 Mods\YuhanMod\Lines.txt에 있고, 여기서는 언제 말할지를 정한다. 가게 주인의 말도 여기서 고른다(Keepers).
    /// 대화, 메뉴, 연출 중에는 말하지 않고, 같은 상황이 이어져도 한동안은 되풀이하지 않는다.
    /// </summary>
    internal sealed class Lines : MonoBehaviour
    {
        private sealed class Wish
        {
            public string When, Who;
            public int Rank;
            public float Rest, Until;
            public EmoteKind? Face;
        }

        private const int Chat = 0, Usual = 1, Now = 2, Urgent = 3; // 얼마나 급한 말인지

        private static readonly EmoteKind[] Sore = { EmoteKind.BellyGrowl, EmoteKind.Gloom, EmoteKind.Sigh, EmoteKind.SquintEyes };

        private static readonly Dictionary<string, List<string>> Book = new Dictionary<string, List<string>>();
        private static readonly Dictionary<string, List<string>> Left = new Dictionary<string, List<string>>(); // 상황마다 아직 하지 않은 말
        private static readonly Dictionary<string, string> Last = new Dictionary<string, string>();
        private static readonly Dictionary<string, float> Ready = new Dictionary<string, float>();
        private static Wish _wish;
        private static int _rank;
        private static float _free;  // 덜 급한 말을 다시 꺼내도 되는 시각
        private static bool _hello;

        private FieldControllerC[] _fields;
        private StatusC _st;
        private Vector3 _spot;
        private string _place;
        private float _next, _nextLook, _since, _homeAt, _still, _walk;
        private int _level;
        private bool _dead, _ripe, _dry, _full, _ate;
        private float _upAt;

        public static void Install(Harmony h)
        {
            Load();
            World.Opened += () => new GameObject("YuhanMod.Lines").AddComponent<Lines>();
            GamePlayEventBus.OnGameplayEvent += Hear;
            CombatEventBus.DamageResolved += e =>
            {
                if (e.Damage > 0 && e.Attacker != null && e.Victim != null && e.Victim == PlayerRuntimeHub.Player && !e.VictimDied) Say("맞았을 때", Urgent, 9f, null, 1f, EmoteKind.Ouch);
            };
            WorldClock.OnPhaseChanged += phase =>
                Say(phase == DayPhase.黎明 ? "새벽" : phase == DayPhase.白天 ? "아침" : phase == DayPhase.黄昏 ? "저녁" : "밤", Usual, 60f, null, 25f);
            WorldClock.OnSkipped += (from, to) => { if (to - from > 3600) Say("자고 일어났을 때", Now, 30f, null, 20f); };
            h.Patch(AccessTools.Method(typeof(ItemDefinitionSO), "UseFood"), postfix: new HarmonyMethod(typeof(Lines), nameof(AtePostfix)));
            Eat.Eaten += item => // 생으로 먹었으면 바로 앞의 "요리를 먹을 때" 대신 이 말을 한다
            {
                Crops.Crop c = Array.Find(Crops.All, x => x.Item == item);
                Say("먹을 때", Now, 5f, c != null ? c.Name : "감자", 12f, EmoteKind.HappyEyes);
            };
            CookingCraftController.Crafted += (item, food) => Say("요리를 마쳤을 때", Now, 5f,
                food == null ? null : CookingFormula.HeatMishap(food.quality) != CookingFormula.火候失手.无 ? "실패" : food.successTier != CookSuccessTier.普通 ? "대성공" : item.GetLocalizedName(), 30f);
            BadStomachC.Changed += (sick, layers, why) =>
            {
                // why는 까닭이다. 음식 때문이면 그 음식의 이름이고, "读档"은 저장한 때로 돌아간 것이다
                if (layers != 1 || why == "读档" || PlayerGutSystem.Player == null || sick.gameObject != PlayerGutSystem.Player.gameObject) return;
                Say("배탈이 났을 때", Urgent, 0f, why, 20f, EmoteKind.BellyGrowl);
                Ready["배가 아플 때"] = Time.time + 25f;
            };
            Farm.Shiny += () => Say("반짝이는 작물을 거둘 때", Urgent, 0f, null, 4f, EmoteKind.StarEyes);
            SeedBox.Taken += () => Say("씨앗을 받을 때", Now, 0f);
            Privy.Left += (cured, washed) => Say(cured ? "배탈이 나았을 때" : washed ? "씻고 나왔을 때" : "화장실에 다녀왔을 때", Now, 0f, null, 6f, cured || washed ? EmoteKind.HappyEyes : (EmoteKind?)null);
            Accident.Happened += () => Say("실수했을 때", Now, 0f, null, 15f, EmoteKind.Gloom);
            // 볼일을 다 볼 때까지 기다렸다가, 주인의 말이 끝나면 사과한다
            Keepers.Upset += mess => Say(mess ? "가게에서 볼일을 봤을 때" : "가게에서 방귀를 뀌었을 때", mess ? Urgent : Now, mess ? 0f : 12f, null, mess ? 60f : 9f, EmoteKind.Flustered);
            Monsters.Seen += k => Say("몬스터를 만났을 때", Now, 20f, k.Name, 2f, EmoteKind.Surprise);
            Monsters.Beaten += k => Say("몬스터를 물리쳤을 때", k == Monsters.King ? Urgent : Now, k == Monsters.King ? 0f : 12f, k.Name, 2f, k == Monsters.King ? EmoteKind.Victory : (EmoteKind?)null);
            Monsters.Calm += () => Say("싸움이 끝났을 때", Usual, 30f);
        }

        /// <summary>처음 대사를 깔고, 사용자의 파일에 있는 상황은 그 내용으로 바꾼다. 혼잣말을 꺼 두어도 가게 주인은 말하므로 필요할 때 읽는다.</summary>
        private static void Load()
        {
            if (Book.Count > 0) return;
            Read(Files.Text("Lines.txt"));
            Read(File.ReadAllText(Files.Extract("Lines.txt")));
        }

        private static void Read(string text)
        {
            HashSet<string> here = new HashSet<string>();
            List<string> lines = null;
            foreach (string raw in text.Split('\n'))
            {
                string s = raw.Trim();
                if (s.Length == 0 || s[0] == '#') continue;
                if (s[0] != '[' || s[s.Length - 1] != ']') { if (lines != null) lines.Add(s); continue; }
                string key = Key(s.Substring(1, s.Length - 2));
                if (here.Add(key)) Book[key] = new List<string>();
                lines = Book[key];
            }
        }

        /// <summary>주인공이 음식을 한입 먹었을 때. 동료에게 먹인 것은 뺀다.</summary>
        private static void AtePostfix(ItemDefinitionSO __instance, GameObject user, GameObject target)
        {
            if ((target != null ? target : user) != PlayerRuntimeHub.Player) return;
            if (_me != null) _me._ate = true;
            Say("요리를 먹을 때", Now, 5f, __instance.GetLocalizedName(), 12f, __instance.eatBadStomachLayers > 0 ? EmoteKind.SquintEyes : EmoteKind.HappyEyes);
        }

        /// <summary>게임이 스스로 알려 주는 일들.</summary>
        private static void Hear(string what)
        {
            switch (what)
            {
                case "crop.planted": Say("작물을 심을 때", Usual, 30f); break;
                case "crop.harvested": Say("작물을 거둘 때", Now, 12f); break;
                case "shop.purchased": Say("물건을 샀을 때", Usual, 20f, null, 60f); break; // 가게를 닫은 뒤에
                case "loot.picked": Say("물건을 주웠을 때", Chat, 60f); break;
                case "quest.completed": Say("의뢰를 마쳤을 때", Now, 5f, null, 20f); break;
            }
        }

        // ── 말하기 ───────────────────────────────────────────
        private static string Key(string s) => s.Replace(" ", "");

        /// <summary>
        /// 하고 싶은 말을 적어 둔다. 지금 말할 수 없으면(메뉴가 열려 있거나 다른 말을 하는 중) wait초까지 기다렸다가 한다.
        /// </summary>
        private static void Say(string when, int rank, float rest, string who = null, float wait = 3f, EmoteKind? face = null)
        {
            float ready;
            if (_me == null || (Ready.TryGetValue(when, out ready) && Time.time < ready)) return;
            if (_wish != null && _wish.Rank > rank && Time.time < _wish.Until) return;
            _wish = new Wish { When = when, Who = who, Rank = rank, Rest = rest / Extras.Lines, Until = Time.time + wait, Face = face };
        }

        /// <summary>한 상황의 말을 모두 한 번씩 하기 전에는 같은 말을 되풀이하지 않는다.</summary>
        internal static string Pick(string when, string who = null)
        {
            Load();
            string key = Key(when), own = Key(when + ":" + who), last;
            List<string> lines, left;
            if (Book.TryGetValue(own, out lines) && lines.Count > 0) key = own; // 그 작물이나 몬스터에 맞춘 말이 먼저다
            else if (!Book.TryGetValue(key, out lines) || lines.Count == 0) return null;
            if (!Left.TryGetValue(key, out left) || left.Count == 0)
            {
                Last.TryGetValue(key, out last);
                Left[key] = left = lines.Where(l => l != last).ToList(); // 방금 한 말로 다시 시작하지도 않는다
                if (left.Count == 0) left.Add(lines[0]);
            }
            int i = UnityEngine.Random.Range(0, left.Count);
            Last[key] = last = left[i];
            left.RemoveAt(i);
            return last;
        }

        /// <summary>대화, 메뉴, 이야기, 화장실, 쓰러짐처럼 혼잣말이 어울리지 않는 때.</summary>
        private bool Quiet => World.ScreenBusy || NarrativeDirector.IsBusy
            || StoryCameraGate.IsControllingCamera || HoldUrge.InTutorial || Privy.Busy || _st.dead || _st.IsLyingDown || _st.isBeingExecuted || Time.time < _upAt || !HoldUrge.Calm;

        private static Lines _me;

        private void Awake()
        {
            _me = this;
            _wish = null;
            _fields = FindObjectsByType<FieldControllerC>();
        }

        private void Update()
        {
            if (Time.time >= _next)
            {
                _next = Time.time + 0.25f;
                Watch();
            }
            if (_st == null || (_hello && _wish == null && !Bubble.Showing)) return;
            bool quiet = Quiet;
            if (quiet) Bubble.Stop();
            else if (!_hello) { _hello = true; Say("게임을 시작할 때", Now, 0f); } // 처음으로 움직일 수 있게 된 순간
            if (_wish != null && Time.time > _wish.Until) _wish = null;
            if (_wish == null) return;
            // 급한 말은 하던 말을 끊고, 보통 말은 끝나기를 기다리고, 잡담은 한참 조용할 때만 한다. 남의 말은 끊지 않는다
            if (quiet || Bubble.Answering || (Bubble.Showing && _wish.Rank <= Mathf.Max(_rank, Usual)) || (_wish.Rank <= Usual && Time.time < _free)) return;
            Wish w = _wish;
            _wish = null;
            string text = Pick(w.When, w.Who);
            if (text == null) return;
            _rank = w.Rank;
            _free = Time.time + 9f;
            Ready[w.When] = Time.time + w.Rest;
            Bubble.Say(text);
            MangaEmotePlayer face = w.Face != null ? MangaEmotePlayer.For(_st.gameObject) : null;
            if (face != null) face.Play(w.Face.Value);
        }

        // ── 지켜보기 ─────────────────────────────────────────
        private void Watch()
        {
            StatusC st = PlayerRuntimeHub.Status;
            PlayerGutSystem gut = PlayerGutSystem.Player;
            if (st == null || gut == null) { _st = null; return; }
            Vector3 p = st.transform.position;
            if (st != _st)
            {
                _st = st;
                _level = st.level;
                _dead = false;
                _place = null;
                _spot = p;
                _still = _walk = Time.time;
            }
            Body(st, gut);
            Around(p);
            if (Time.time >= _nextLook)
            {
                _nextLook = Time.time + 2f;
                Look(p);
            }
        }

        private void Body(StatusC st, PlayerGutSystem gut)
        {
            if (_dead && !st.dead) { _upAt = Time.time + 1.5f; Say("쓰러졌다 일어났을 때", Urgent, 0f, null, 15f); } // 화면이 다시 밝아진 뒤에
            _dead = st.dead;
            if (st.level > _level) Say("레벨이 올랐을 때", Urgent, 0f, null, 6f, EmoteKind.Victory);
            _level = st.level;
            if (PlayerCombatStateC.isInCombat && st.health < st.totalMaxHealth * 0.45f) Say("체력이 적을 때", Urgent, 45f, null, 1f, EmoteKind.Panic);

            SatietyC food = SatietyC.Of(st.gameObject);
            if (food != null)
            {
                if (_ate && food.Normalized > 0.92f) Say("배부를 때", Now, 60f, null, 12f);
                else if (food.Normalized < 0.03f) Say("몹시 배고플 때", Usual, 100f, null, 1f, EmoteKind.TearyEyes);
                else if (food.Normalized < 0.15f) Say("배고플 때", Usual, 170f, null, 1f, EmoteKind.BellyGrowl);
                _ate = false;
            }
            if (Time.time < _since + 5f) return; // 집이나 마을에 왔다는 말이 먼저다
            if (Privy.Ill(gut)) Say("배가 아플 때", Usual, 40f, null, 1f, Sore[UnityEngine.Random.Range(0, Sore.Length)]);
            if (Accident.Dirty) Say("찝찝할 때", Usual, 45f, null, 1f, EmoteKind.Sigh);
            if (!ContentPreferences.ExcretionEnabled) return;
            if (gut.UrgeNormalized >= 0.8f) Say("화장실이 급할 때", Usual, 60f, null, 1f);
            else if (gut.UrgeNormalized >= 0.5f) Say("화장실에 가고 싶을 때", Usual, 170f, null, 1f);
        }

        /// <summary>집, 마을, 들판을 드나들 때와 한참 서 있거나 걸을 때.</summary>
        private void Around(Vector3 p)
        {
            string place = new Vector2(p.x + 146f, p.z + 51f).sqrMagnitude < 22f * 22f ? "집" : p.z > 62f && p.x > -205f && p.x < -62f ? "마을" : "들판";
            float now = Time.time;
            if (_place == "집") _homeAt = now;
            if (place != _place)
            {
                float stayed = now - _since;
                if (place == "마을" && _place != null) Say("마을에 왔을 때", Usual, 300f, null, 8f);
                else if (place == "집" && _place != null && now - _homeAt > 45f) Say("집에 왔을 때", Usual, 200f, null, 8f, EmoteKind.HappyEyes);
                else if (_place == "집" && stayed > 20f) Say("집을 나설 때", Usual, 300f);
                _place = place;
                _since = _walk = now;
            }
            if ((p - _spot).sqrMagnitude > 0.5f * 0.5f) { _spot = p; _still = now; }
            if (PlayerCombatStateC.isInCombat || now - _still > 3f) _walk = now;
            if (now - _still > 35f) Say("심심할 때", Chat, 75f, null, 1f, EmoteKind.Humming);
            else if (place == "들판" && now - _walk > 20f) Say(WorldClock.IsNight ? "밤길을 걸을 때" : "들판을 걸을 때", Chat, 100f, null, 1f);
        }

        /// <summary>곁에 있는 밭과 가방을 살핀다.</summary>
        private void Look(Vector3 p)
        {
            bool ripe = false, dry = false;
            foreach (FieldControllerC f in _fields)
            {
                if (f == null || (f.transform.position - p).sqrMagnitude > 11f * 11f) continue;
                for (int i = 0; f.GetSlot(i) != null; i++)
                {
                    CropSlotC s = f.GetSlot(i);
                    if (s.planted == null) continue;
                    if (s.IsWithered) dry = true;
                    else if (s.state == CropSlotC.SlotState.可收获) ripe = true;
                }
            }
            // 집에 왔다는 인사를 막 했더라도 이어서 말하되, 그사이에 거뒀거나 멀어졌으면 하지 않는다
            if (ripe && !_ripe) Say("작물이 다 자랐을 때", Usual, 60f, null, 12f);
            else if (!ripe && _wish != null && _wish.When == "작물이 다 자랐을 때") _wish = null;
            if (dry && !_dry) Say("작물이 시들었을 때", Usual, 120f, null, 12f);
            else if (!dry && _wish != null && _wish.When == "작물이 시들었을 때") _wish = null;
            _ripe = ripe;
            _dry = dry;

            bool full = PlayerRuntimeHub.Inventory != null && Farm.Room(PlayerRuntimeHub.Inventory, Crops.Potato, false) == 0;
            if (full && !_full) Say("가방이 가득 찼을 때", Now, 120f, null, 20f);
            _full = full;
        }
    }
}
