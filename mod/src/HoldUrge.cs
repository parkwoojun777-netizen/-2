using System;
using System.Collections.Generic;
using System.Linq;
using Combat;
using Combat.FSM;
using Fart;
using Growth;
using HarmonyLib;
using Locomotion;
using MangaEmote;
using Narrative;
using Petting;
using PlayerFSM;
using PlayerV2;
using SkillNotes;
using UnityEngine;

namespace YuhanMod
{
    /// <summary>
    /// 배설 게이지에 따라 저절로 움직이는 참기. 찰수록 걸음이 참는 동작에 가까워지고(HoldPose, HoldGait),
    /// 가스가 조금씩 새다가, 가득 차면 게임에 원래 있는 배설 시퀀스를 강제로 시작한다.
    /// </summary>
    public sealed class HoldUrge : MonoBehaviour
    {
        private const float BurstSeconds = 1.3f; // "더는 못 참아!" 하고 버티는 시간

        // 설정 (Mods/YuhanMod/HoldUrge.ini)
        private float _start = 25f, _slow = 20f, _leakFrom = 40f, _leakFirst = 14f, _leakFull = 3f, _leakGas = 2f, _leakVolume = 80f;
        private float _force = 100f, _perMinute, _showPose = 1f, _showMessage = 1f;

        public static HoldUrge Instance { get; private set; }

        /// <summary>참는 정도. 0 = 평소, 1 = 한계.</summary>
        public float Level { get; private set; }

        /// <summary>쓰다듬기, 볼일, 배설 직전 같은 특별한 동작 중이 아닌지. 혼잣말을 해도 되는 때다.</summary>
        internal static bool Calm => Instance == null || Instance.Gut == null
            || !((Instance._poop != null && Instance._poop.IsDefecating) || Instance.Bursting || (Instance.Pet != null && Instance.Pet.IsBeingPetted));

        /// <summary>한계에 닿아 배설 시퀀스가 시작되기 직전.</summary>
        public bool Bursting => _burstAt > 0f;

        /// <summary>샐 때마다 1씩 는다. HoldPose 가 움찔할 때를 안다.</summary>
        public int JoltCount { get; private set; }
        public float JoltSize { get; private set; }

        /// <summary>공격, 피격, 대화 장면 등이 아니라 평소처럼 서 있거나 걷는 중인지.</summary>
        public bool Free { get; private set; }

        public PlayerGutSystem Gut { get; private set; }
        public V2Actor Actor { get; private set; }
        public PettableC Pet { get; private set; }
        public LocomotionV2State Loco => Actor != null && Actor.Actions != null ? Actor.Actions.Locomotion : null;

        private PlayerDefecation _poop;
        private FartSkillCaster _caster;
        private BellyRubFartConfigSO _smallLeak;
        private FootPhase _swing;
        private float _leak, _leakGoal = 1f, _burstAt, _nextTry, _nextEmote, _nextFill;
        private bool _warned;

        private static AccessTools.FieldRef<PlayerDefecation, bool> _forceNext;

        public static void Install(Harmony h)
        {
            _forceNext = AccessTools.FieldRefAccess<PlayerDefecation, bool>("_forceNext");
            h.Patch(AccessTools.Method(typeof(DefecationHoldHint), "NotifyStarted"),
                prefix: new HarmonyMethod(typeof(HoldUrge), nameof(HintPrefix)));
            GameObject go = new GameObject("YuhanMod.HoldUrge");
            DontDestroyOnLoad(go);
            Instance = go.AddComponent<HoldUrge>();
            HoldGait.Install(h);
            if (Instance._showPose != 0f) HoldPose.Install(h, go);
        }

        /// <summary>강제로 시작된 배설은 움직여서 멈출 수 없으므로 "움직이면 일어남" 안내를 띄우지 않는다.</summary>
        private static bool HintPrefix(PlayerDefecation defec) => defec == null || !defec.ForcedSession;

        private void Awake()
        {
            Ini ini = new Ini("HoldUrge.ini");
            ini.Read("StartPercent", ref _start, 95f);
            ini.Read("SlowPercent", ref _slow, 70f);
            ini.Read("LeakStartPercent", ref _leakFrom, 99f);
            ini.Read("LeakSecondsFirst", ref _leakFirst);
            ini.Read("LeakSecondsFull", ref _leakFull);
            ini.Read("LeakGas", ref _leakGas);
            ini.Read("LeakVolume", ref _leakVolume, 100f);
            ini.Read("ForcePercent", ref _force, 100f);
            if (_force > 0f) _force = Mathf.Max(_force, 15f); // 배설이 끝나도 게이지가 조금 남으므로, 너무 낮으면 끝없이 되풀이된다
            ini.Read("UrgePerMinute", ref _perMinute);
            ini.Read("ShowPose", ref _showPose);
            ini.Read("ShowMessage", ref _showMessage);
        }

        private void Bind(PlayerGutSystem gut)
        {
            if (gut == Gut) return;
            Gut = gut;
            Level = _burstAt = _nextTry = _leak = 0f;
            Free = _warned = false;
            _poop = gut != null ? gut.GetComponent<PlayerDefecation>() : null;
            _caster = gut != null ? gut.GetComponentInChildren<FartSkillCaster>(true) : null;
            Actor = gut != null ? gut.GetComponentInChildren<V2Actor>(true) : null;
            Pet = gut != null ? gut.GetComponentInChildren<PettableC>(true) : null;
        }

        private void Update()
        {
            Bind(PlayerGutSystem.Player);
            if (Gut == null) return;

            float dt = Time.deltaTime, urge = Gut.UrgeNormalized;
            bool busy = _poop != null && _poop.IsDefecating;
            // 설정에서 배설 콘텐츠를 꺼 둔 사람에게는 이 기능 전체가 나타나지 않는다
            bool on = ContentPreferences.ExcretionEnabled && !PlayerInputGate.Hard && !busy && !(Gut.status != null && Gut.status.dead);
            Free = on && IsFree();
            float goal = on ? Mathf.Clamp01((urge - _start / 100f) / (1f - _start / 100f)) : 0f;
            Level = Mathf.MoveTowards(Level, goal, dt * (goal > Level ? 0.6f : 1.2f));
            HoldGait.Speed = Bursting ? 0.3f : 1f - _slow / 100f * Mathf.Clamp01(Level);
            if (!on || dt <= 0f) { _burstAt = 0f; return; }

            Fill();
            if (Privy.Busy) { _burstAt = _leak = 0f; return; } // 화장실에 들어가는 중에는 기다려 준다
            Leak(urge, dt);
            Force(urge);
            if (Level > 0.5f && Free && Time.time >= _nextEmote)
            {
                if (_nextEmote > 0f) Emote(Level > 0.8f ? EmoteKind.Panic : EmoteKind.Sweat);
                _nextEmote = Time.time + UnityEngine.Random.Range(6f, 9f);
            }
        }

        /// <summary>공격, 구르기, 먹기, 피격, 쓰러짐, 쓰다듬기, 대화 장면 등에서는 원래 동작에 양보한다.</summary>
        private bool IsFree()
        {
            StatusC st = Gut.status;
            if (st != null && (st.IsLyingDown || st.isBeingExecuted || st.isInHitStun)) return false;
            if (Actor != null && Actor.IsActive)
            {
                if (Actor.Runner.Current != Actor.Actions.Locomotion) return false;
                LocomotionAnimDriver d = Actor.driver;
                if (d != null)
                    for (int i = 1; i <= 3; i++)
                    {
                        LocomotionLayerPlayer l = d.Layer(i);
                        if (l != null && l.Playing) return false;
                    }
            }
            if (Pet != null && Pet.IsBeingPetted) return false;
            if (SkillNoteCasting.IsCasting(Gut.gameObject)) return false;
            return !(StoryCinePlayer.Exists && StoryCinePlayer.Instance.InSession);
        }

        // ── 저절로 차기 (기본은 꺼짐) ─────────────────────────────
        private void Fill()
        {
            if (_perMinute <= 0f || Time.time < _nextFill) return;
            if (_nextFill > 0f && !InTutorial) Gut.AddUrge(Gut.MaxUrge * _perMinute / 100f / 60f);
            _nextFill = Time.time + 1f;
        }

        // ── 조금씩 새기 ───────────────────────────────────────
        private void Leak(float urge, float dt)
        {
            FootPhase swing = Loco != null && Loco.CurrentPhase == LocomotionV2State.Phase.Loop ? Actor.driver.SwingFoot : FootPhase.Unknown;
            bool step = swing == FootPhase.Unknown || swing != _swing;
            _swing = swing;
            if (_leakGas <= 0f || urge < _leakFrom / 100f) { _leak = 0f; return; }

            float full = Mathf.InverseLerp(_leakFrom / 100f, 1f, urge);
            _leak += dt / Mathf.Max(0.5f, Mathf.Lerp(_leakFirst, _leakFull, Mathf.Sqrt(full)));
            if (_leak < _leakGoal || !step || !CanLeak()) return; // 걷는 중에는 발을 디디는 순간에 맞춘다
            _leak = 0f;
            _leakGoal = UnityEngine.Random.Range(0.6f, 1.4f);

            if (_smallLeak == null) _smallLeak = SmallLeak();
            float strength = 0.5f + 0.5f * full;
            if (PettingBellyFart.PlaySmallFart(_caster, _smallLeak)) _caster.audioSource.volume *= _leakVolume / 100f * strength;
            Gut.gas.TryConsume(_leakGas);
            Jolt(strength);
            if (UnityEngine.Random.value < 0.3f) Emote(EmoteKind.Blush);
        }

        private bool CanLeak()
        {
            return Free && _caster != null && !_caster.IsPlaying && !Gut.IsLowerLeaking && !NarrativeDirector.IsBusy
                && Gut.gas != null && Gut.gas.CanAfford(_leakGas)
                && !StatusEffects.Has(Gut.gameObject, StatusEffectKind.禁止放屁) && !CombatantBrain.AllyFartBanned(_caster);
        }

        /// <summary>게임의 "작은 방귀"에서 소리와 작은 구름만 쓴다. 옷을 날리고 물건을 미는 바람은 뺀다.</summary>
        private static BellyRubFartConfigSO SmallLeak()
        {
            BellyRubFartConfigSO cfg = Instantiate(PettingBellyFart.Config);
            if (cfg.小屁技能 == null) return cfg;
            FartSkillAsset a = cfg.小屁技能 = Instantiate(cfg.小屁技能);
            a.WindRequirements = new List<WindRequirement>();
            a.EnableMoveWind = a.Wind.driveSceneWind = a.Wind.pushRigidbodies = false;
            return cfg;
        }

        // ── 가득 차면 강제로 ───────────────────────────────────
        private void Force(float urge)
        {
            bool full = _force > 0f && urge >= _force / 100f - 0.0005f;
            if (!full) { _burstAt = 0f; _warned = false; return; }
            if (PlayerCombatStateC.isInCombat)
            {
                // 게임이 전투 중 배설을 막으므로 끝날 때까지 버틴다
                _burstAt = 0f;
                if (!_warned) { _warned = true; Say("지금은 안 돼…!"); Jolt(1f); }
                return;
            }
            _warned = false;
            if (Bursting)
            {
                if (Time.time >= _burstAt && CanForce()) Begin();
                else if (Time.time > _burstAt + 4f) _burstAt = 0f;
            }
            else if (Time.time >= _nextTry && CanForce())
            {
                _burstAt = Time.time + BurstSeconds;
                Say("더는 못 참아!");
                Emote(EmoteKind.Panic);
                Jolt(1f);
            }
        }

        private bool CanForce()
        {
            string who;
            StatusC st = Gut.status;
            return Free && _poop != null && !Gut.IsLowerLeaking && !NarrativeDirector.IsBusy && !InTutorial
                && !PlayerInputGate.UiModal && !PlayerInputGate.Frozen(st) && (st == null || st.canControl)
                && !(Loco != null && Loco.IsAirborne) && !_poop.OtherIsDefecating(out who);
        }

        /// <summary>일부러 뀐 방귀가 아니라 참다가 새어 나온 것인지.</summary>
        internal static bool IsLeak(FartSkillAsset a) => Instance != null && Instance._smallLeak != null && Instance._smallLeak.小屁技能 == a;

        /// <summary>튜토리얼은 정해진 곳에서 볼일을 보는 것까지 기다리므로 끼어들지 않는다.</summary>
        internal static bool InTutorial => NarrativeDirector.Runs.Any(r => r != null && r.graph != null && r.graph.resumable);

        /// <summary>게임이 "배탈"로 강제 배설을 시작할 때와 같은 순서를 밟는다.</summary>
        private void Begin()
        {
            _burstAt = 0f;
            _nextTry = Time.time + 5f;
            string reason;
            IPlayerActionHost host = PlayerActionHost.Active(_poop);
            _poop.ArmForcedBegin();
            bool ok = host != null ? host.RequestDefecate(out reason) : _poop.TryBegin(out reason);
            if (ok) return;
            _forceNext(_poop) = false; // 거절되면 다음에 직접 볼일을 볼 때 강제로 바뀌지 않게 되돌린다
            Debug.Log("[YuhanMod] 강제 배설을 미룸: " + reason);
        }

        // ── 반응 ─────────────────────────────────────────────
        private void Jolt(float size)
        {
            JoltSize = size;
            JoltCount++;
        }

        private void Emote(EmoteKind kind)
        {
            MangaEmotePlayer player = MangaEmotePlayer.For(Gut.gameObject);
            if (player != null) player.Play(kind);
        }

        private void Say(string s)
        {
            if (_showMessage != 0f) HeadText.Show(s);
        }
    }
}
