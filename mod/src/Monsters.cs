using System;
using System.Collections.Generic;
using System.Linq;
using Combat;
using HarmonyLib;
using Narrative;
using SkillNotes;
using UnityEngine;

namespace YuhanMod
{
    internal enum Move { Bump, Spit, Stomp, Butt, Roll }

    /// <summary>몬스터 한 종류.</summary>
    internal sealed class Kind
    {
        public string Name;
        public Move Attack;
        public Color Color;
        public int Health, Hit, Exp, Cash;
        public float Size, See, Speed; // See = 먼저 알아채고 덤비는 거리. 0이면 맞기 전에는 덤비지 않는다
        public string[] Carry;         // 뱃속이나 몸에 지니고 다니다가 떨어뜨리는 작물
    }

    /// <summary>
    /// 집 밖 들판의 몬스터들을 놓고, 싸움에서 지켜야 할 약속을 정한다.
    /// 캐릭터는 이 몬스터들 때문에 쓰러지지 않는다. 체력이 얼마 안 남으면 몬스터가 물러난다.
    /// </summary>
    internal sealed class Monsters : MonoBehaviour
    {
        private const float Near = 14f, Far = 55f, Gone = 85f; // 눈앞에서 갑자기 나타나지 않는 거리, 나타나는 거리, 치우는 거리

        public static readonly Kind Green = new Kind { Name = "초록 슬라임", Attack = Move.Bump, Color = Hex(0x6fd35a), Health = 20, Hit = 4, Exp = 6, Cash = 2, Size = 0.75f, Speed = 2.2f, Carry = new[] { "감자", "감자", "당근", "딸기" } };
        public static readonly Kind Blue = new Kind { Name = "파란 슬라임", Attack = Move.Spit, Color = Hex(0x4fb4f0), Health = 22, Hit = 5, Exp = 8, Cash = 3, Size = 0.75f, See = 9f, Speed = 2.4f, Carry = new[] { "토마토", "딸기", "당근" } };
        public static readonly Kind Mushroom = new Kind { Name = "버섯돌이", Attack = Move.Butt, Color = Hex(0xc8553d), Health = 30, Hit = 6, Exp = 9, Cash = 3, Size = 1.15f, See = 7.5f, Speed = 2f, Carry = new[] { "양배추", "옥수수", "감자" } };
        public static readonly Kind Burr = new Kind { Name = "밤송이", Attack = Move.Roll, Color = Hex(0x8a5a33), Health = 24, Hit = 5, Exp = 8, Cash = 3, Size = 0.85f, See = 8f, Speed = 2.2f, Carry = new[] { "옥수수", "감자" } };
        public static readonly Kind King = new Kind { Name = "왕슬라임", Attack = Move.Stomp, Color = Hex(0xa76be0), Health = 130, Hit = 9, Exp = 60, Cash = 30, Size = 2.3f, See = 10f, Speed = 2.2f, Carry = new[] { "호박" } };
        public static readonly Kind Tiny = new Kind { Name = "꼬마 슬라임", Attack = Move.Bump, Color = Hex(0xa76be0), Health = 8, Hit = 3, Exp = 2, Cash = 1, Size = 0.5f, See = 14f, Speed = 2.8f, Carry = new[] { "딸기", "감자" } };

        private sealed class Spot
        {
            public readonly Kind Kind;
            public readonly float X, Z;
            public readonly Mob[] Mobs;
            public readonly float[] Ready; // 다시 나타날 시각

            public Spot(Kind kind, int count, float x, float z)
            {
                Kind = kind;
                X = x;
                Z = z;
                int n = kind == King ? 1 : Mathf.Max(1, Mathf.RoundToInt(count * Extras.Monsters));
                Mobs = new Mob[n];
                Ready = new float[n];
            }
        }

        /// <summary>플레이어를 처음 알아챔 / 물리침 / 플레이어가 맞음 / 싸움이 끝남.</summary>
        public static event Action<Kind> Seen, Beaten, Stung;
        public static event Action Calm;

        private static Monsters _me;
        private static float _mercy, _lastFight;
        private static bool _fought;
        private Spot[] _spots;
        private float _next;
        private bool _off;

        private static Color Hex(int c) => new Color(((c >> 16) & 255) / 255f, ((c >> 8) & 255) / 255f, (c & 255) / 255f);

        public static void Install(Harmony h)
        {
            World.Opened += () => new GameObject("YuhanMod.Monsters").AddComponent<Monsters>();
            // 게임의 기술 가운데는 적에게 달라붙거나 적을 붙들고 함께 연출하는 것이 있다. 이 몬스터들은 그런 기술의 상대가 되지 않는다
            h.Patch(AccessTools.Method(typeof(SkillStagingSpec), "TryStage"), prefix: new HarmonyMethod(typeof(Monsters), nameof(StagePrefix)));
            h.Patch(AccessTools.Method(typeof(SkillNoteCasterC), "ResolveTargets"), postfix: new HarmonyMethod(typeof(Monsters), nameof(TargetPostfix)));
        }

        private static bool IsMob(GameObject go) => go != null && go.GetComponentInParent<Mob>() != null;

        private static bool StagePrefix(Transform victim) => victim == null || !IsMob(victim.gameObject);

        private static void TargetPostfix(SkillNoteAsset asset, List<GameObject> ____targetScratch, ref GameObject __result)
        {
            if (__result == null || !asset.AllNotes().Any(n => n is TargetPerformNote || n is BoneAlignNote)) return;
            ____targetScratch.RemoveAll(IsMob);
            if (IsMob(__result)) __result = ____targetScratch.Count > 0 ? ____targetScratch[0] : null;
        }

        private void Awake()
        {
            _me = this;
            _fought = false;
            _spots = new[]
            {
                new Spot(Green, 3, -112f, -44f), // 밭에서 동쪽으로 조금 나간 들판
                new Spot(Burr, 2, -96f, -58f),
                new Spot(Blue, 2, -98f, -22f),
                new Spot(Mushroom, 2, -114f, -4f),
                new Spot(Green, 2, -102f, 14f),  // 마을로 가는 길
                new Spot(Mushroom, 2, -82f, 14f),
                new Spot(Blue, 2, -70f, -6f),
                new Spot(Burr, 2, -64f, -38f),
                new Spot(King, 1, -80f, -111f),  // 남동쪽 언덕 꼭대기
            };
        }

        private void Update()
        {
            if (Time.time < _next || PlayerRuntimeHub.Player == null) return;
            _next = Time.time + 0.5f;
            _off = HoldUrge.InTutorial || StoryGate.CinematicActive; // 튜토리얼과 이야기 장면을 방해하지 않는다
            Vector3 p = PlayerRuntimeHub.Player.transform.position;
            foreach (Mob m in Mob.All.ToArray())
                if (_off || (m.transform.position - p).sqrMagnitude > Gone * Gone) Destroy(m.gameObject);
            if (!_off)
                foreach (Spot s in _spots)
                    if (new Vector2(s.X - p.x, s.Z - p.z).sqrMagnitude < Far * Far)
                        for (int i = 0; i < s.Mobs.Length; i++)
                        {
                            Vector3 at;
                            if (s.Mobs[i] == null && Time.time >= s.Ready[i] && Free(s.X, s.Z, s.Kind.Size * 0.6f, out at) && (at - p).sqrMagnitude > Near * Near)
                                s.Mobs[i] = Mob.Make(s.Kind, at, new Vector3(s.X, at.y, s.Z));
                        }
            CalmDown();
        }

        /// <summary>자리 근처에서 바위나 나무에 걸리지 않는 땅을 고른다.</summary>
        internal static bool Free(float x, float z, float room, out Vector3 at)
        {
            for (int i = 0; i < 10; i++)
            {
                Vector2 r = UnityEngine.Random.insideUnitCircle * 6f;
                at = World.Ground(x + r.x, z + r.y);
                if (!Physics.CheckSphere(at + Vector3.up * (room + 0.35f), room, ~(1 << 6), QueryTriggerInteraction.Ignore)
                    && Mathf.Abs(World.Ground(at.x + 1f, at.z).y - at.y) < 0.6f && Mathf.Abs(World.Ground(at.x, at.z + 1f).y - at.y) < 0.6f) return true;
            }
            at = Vector3.zero;
            return false;
        }

        // ── 싸움의 약속 ─────────────────────────────────────────
        /// <summary>대화, 메뉴, 이야기 장면 중에는 몬스터도 멈춰 있는다.</summary>
        public static bool Paused => PlayerInputGate.Hard || PlayerInputGate.UiModal || StoryGate.CinematicActive || StoryGate.DialogueOpen;

        /// <summary>지금 덤벼도 되는 플레이어. 쓰러졌거나 약해졌거나 집, 화장실에 있으면 없는 것으로 친다.</summary>
        public static Transform Target
        {
            get
            {
                StatusC s = PlayerRuntimeHub.Status;
                if (s == null || s.dead || s.IsLyingDown || s.IsInFinalKnockdownPhase || Privy.Busy || s.health <= Keep(s)) return null;
                Vector3 p = s.transform.position;
                return Home(p) ? null : s.transform;
            }
        }

        /// <summary>집과 밭 둘레, 그리고 마을 쪽으로는 따라오지 않는다.</summary>
        internal static bool Home(Vector3 p) => new Vector2(p.x + 146f, p.z + 51f).sqrMagnitude < 22f * 22f || p.z > 45f;

        /// <summary>게임은 체력이 25% 아래로 내려가는 순간 캐릭터를 쓰러뜨린다. 그 바로 위까지만 깎는다.</summary>
        private static int Keep(StatusC s)
        {
            float line = s.knockdownThresholdsPercent == null || s.knockdownThresholdsPercent.Length == 0 ? 0f : s.knockdownThresholdsPercent.Where(t => t < 0.998f).DefaultIfEmpty(0f).Max();
            return Mathf.FloorToInt(line * s.totalMaxHealth) + 1;
        }

        /// <summary>몬스터가 플레이어를 맞힘. 막기, 구르기, 튕겨 내기는 게임의 계산을 그대로 따른다.</summary>
        public static bool Hit(Kind kind, GameObject by)
        {
            StatusC s = PlayerRuntimeHub.Status;
            if (Paused || Target == null || Time.time < _mercy) return false;
            _mercy = Time.time + 1.1f; // 여럿이 덤벼도 연달아 맞지는 않는다
            Fight();
            if (Extras.MonsterDamage <= 0f) return true;
            int story = s.storyMinHealth; // 게임이 이야기 싸움에서 쓰는 "이 아래로는 안 깎임"을 빌린다
            s.storyMinHealth = Mathf.Max(story, Keep(s));
            DamageResult r;
            try { r = s.OnDamage(Mathf.Max(1, Mathf.RoundToInt(kind.Hit * Extras.MonsterDamage)), 0, by, false, DamageIncomingAttackKind.OpponentMelee); }
            finally { s.storyMinHealth = story; }
            if (r.isHit && Stung != null) Stung(kind);
            return true;
        }

        /// <summary>싸우는 중이라고 적어 둔다.</summary>
        public static void Fight()
        {
            _fought = true;
            _lastFight = Time.time;
        }

        public static void Notice(Kind kind)
        {
            Fight();
            if (Seen != null) Seen(kind);
        }

        public static void Beat(Mob mob)
        {
            Fight();
            foreach (Spot s in _me._spots)
            {
                int i = Array.IndexOf(s.Mobs, mob);
                if (i >= 0) s.Ready[i] = Time.time + Extras.MonsterRespawn * 60f * (s.Kind == King ? 4f : 1f);
            }
            if (Beaten != null) Beaten(mob.Kind);
        }

        /// <summary>게임은 싸움이 끝나고도 30초 동안 전투 자세로 둔다. 덤비던 몬스터가 다 사라지면 바로 풀어 준다.</summary>
        private static void CalmDown()
        {
            if (!_fought) return;
            if (Mob.All.Any(m => m.Angry)) { _lastFight = Time.time; return; }
            if (Time.time < _lastFight + 3f) return;
            _fought = false;
            Transform p = PlayerRuntimeHub.Player.transform;
            bool others = Physics.OverlapSphere(p.position, 25f, 1 << 7, QueryTriggerInteraction.Ignore).Select(c => c.GetComponentInParent<StatusC>())
                .Any(s => s != null && !s.dead && s.characterRole == CharacterRole.Enemy && s.GetComponent<Mob>() == null);
            if (PlayerCombatStateC.isInCombat && !others) PlayerCombatStateC.RequestExitCombat();
            if (Calm != null) Calm();
        }
    }
}
