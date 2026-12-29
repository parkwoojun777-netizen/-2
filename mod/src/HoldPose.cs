using System;
using System.Collections.Generic;
using System.Linq;
using Characters;
using HarmonyLib;
using Locomotion;
using Narrative;
using Petting;
using Undress;
using UnityEngine;

namespace YuhanMod
{
    /// <summary>
    /// 참는 몸짓과 표정. 새 애니메이션 파일 없이, 게임이 그 프레임에 만든 자세 위에 뼈 각도를 덧씌운다.
    /// 그래서 서 있을 때, 걸을 때, 뛸 때 모두 원래 동작과 자연스럽게 이어지고, 게이지에 따라 정도가 달라진다.
    /// 매 프레임 Update 에서 덧씌운 만큼을 되돌리고 LateUpdate 에서 다시 얹으므로 자세가 누적되지 않는다.
    /// </summary>
    [DefaultExecutionOrder(970)] // 이동 애니메이션(960) 다음, 귀·꼬리(1000) 이전
    public sealed class HoldPose : MonoBehaviour
    {
        private const float Tau = Mathf.PI * 2f;

        private sealed class Bone
        {
            public Transform T;
            public bool Wrote;
            private Quaternion _baseRot, _lastRot;
            private Vector3 _basePos, _lastPos;

            public void Begin() { _baseRot = T.localRotation; _basePos = T.localPosition; }
            public void End() { _lastRot = T.localRotation; _lastPos = T.localPosition; Wrote = true; }

            /// <summary>내가 쓴 값이 그대로 남아 있을 때만 되돌린다. 다른 코드가 그 사이에 썼으면 건드리지 않는다.</summary>
            public void Restore()
            {
                if (!Wrote) return;
                Wrote = false;
                if (T == null) return;
                if (T.localRotation.Equals(_lastRot)) T.localRotation = _baseRot;
                if (T.localPosition.Equals(_lastPos)) T.localPosition = _basePos;
            }
        }

        public static HoldPose Instance { get; private set; }

        /// <summary>지금 화면에 드러나는 정도(0~1).</summary>
        public float Weight { get; private set; }
        public bool Active { get; private set; }

        private PlayerGutSystem _gut;
        private Animator _anim;
        private PettableC _pet;
        private UndressBodyRig _rig;
        private CatEarMotionController[] _ears = new CatEarMotionController[0];
        private TailSwingController[] _tails = new TailSwingController[0];
        private WeaponGripC[] _grips = new WeaponGripC[0];
        private readonly List<Bone> _bones = new List<Bone>();
        private readonly Transform[] _shoulder = new Transform[2], _toe = new Transform[2];
        private readonly Transform[,] _finger = new Transform[2, 3];

        private float _hold, _holdVel, _allow = 1f, _strain, _joltAge = 9f, _joltSize, _still = 1f, _ground = 1f, _walk, _slope;
        private readonly float[] _arm = new float[2];
        private Vector3 _lastRoot;
        private Vector2 _dir = Vector2.up; // 몸 기준 이동 방향 (오른쪽, 앞)
        private float _nextMood;
        private int _seenJolt;

        private PettingFaceDriver _face;
        private CharacterRigC _charRig;
        private bool _faceOn;
        private string _exclusiveOn, _lidShapeOn;
        private readonly Dictionary<string, float> _controls = new Dictionary<string, float>();
        private readonly List<string> _scratch = new List<string>();

        private static System.Reflection.MethodInfo _enterIdle, _stopTable;

        public static void Install(Harmony h, GameObject go)
        {
            Instance = go.AddComponent<HoldPose>();
            _enterIdle = AccessTools.Method(typeof(LocomotionV2State), "EnterIdle");
            _stopTable = AccessTools.Method(typeof(LocomotionV2State), "StopIdleTable");
            h.Patch(AccessTools.Method(typeof(LocomotionV2State), "TickIdleVariants"),
                prefix: new HarmonyMethod(typeof(HoldPose), nameof(IdleVariantsPrefix)));
            h.Patch(AccessTools.Method(typeof(LocomotionV2State), "TickIdleVariant"),
                prefix: new HarmonyMethod(typeof(HoldPose), nameof(IdleVariantPrefix)));
        }

        // ── 기지개 같은 랜덤 대기 동작은 급할 때는 하지 않는다 ─────────
        private static bool TooUrgent(LocomotionV2State s) => Instance != null && Instance.Weight > 0.35f && HoldUrge.Instance.Loco == s;

        private static bool IdleVariantsPrefix(LocomotionV2State __instance) => !TooUrgent(__instance);

        private static void IdleVariantPrefix(LocomotionV2State __instance)
        {
            if (!TooUrgent(__instance) || __instance.CurrentPhase != LocomotionV2State.Phase.IdleVariant) return;
            _stopTable.Invoke(__instance, null);
            _enterIdle.Invoke(__instance, new object[] { 0.25f, "참기", false });
        }

        // ── 플레이어 뼈대 연결 ─────────────────────────────────
        private void Bind(PlayerGutSystem gut)
        {
            if (gut == _gut && (gut == null || _anim != null)) return;
            Finish();
            _gut = gut;
            _rig = null;
            _anim = null;
            _bones.Clear();
            if (gut == null) return;
            _anim = gut.GetComponentsInChildren<Animator>(true).FirstOrDefault(a => a.isHuman && a.gameObject == gut.gameObject)
                ?? gut.GetComponentsInChildren<Animator>(true).FirstOrDefault(a => a.isHuman && a.isActiveAndEnabled);
            UndressBodyRig rig = UndressBodyRig.Build(_anim);
            if (!rig.Valid) return;
            _pet = HoldUrge.Instance.Pet;
            _ears = gut.GetComponentsInChildren<CatEarMotionController>(true);
            _tails = gut.GetComponentsInChildren<TailSwingController>(true);
            for (int i = 0; i < 2; i++)
            {
                bool left = i == 0;
                _shoulder[i] = _anim.GetBoneTransform(left ? HumanBodyBones.LeftShoulder : HumanBodyBones.RightShoulder);
                _toe[i] = _anim.GetBoneTransform(left ? HumanBodyBones.LeftToes : HumanBodyBones.RightToes);
                _finger[i, 0] = _anim.GetBoneTransform(left ? HumanBodyBones.LeftIndexProximal : HumanBodyBones.RightIndexProximal);
                _finger[i, 1] = _anim.GetBoneTransform(left ? HumanBodyBones.LeftMiddleProximal : HumanBodyBones.RightMiddleProximal);
                _finger[i, 2] = _anim.GetBoneTransform(left ? HumanBodyBones.LeftLittleProximal : HumanBodyBones.RightLittleProximal);
            }
            Add(rig.hips); Add(rig.spine); Add(rig.chest); Add(rig.neck); Add(rig.head);
            for (int i = 0; i < 2; i++)
            {
                Add(_shoulder[i]); Add(rig.upperArm[i]); Add(rig.lowerArm[i]); Add(rig.hand[i]);
                Add(rig.upperLeg[i]); Add(rig.lowerLeg[i]); Add(rig.foot[i]);
            }
            _rig = rig;
            _lastRoot = rig.root.position;
            MendHair(gut, rig.hips);
        }

        /// <summary>
        /// 앞옆머리 두 가닥은 꼭짓점 몇십 개가 머리가 아니라 골반뼈에 붙어 있다. 똑바로 서 있으면 티가 안 나지만
        /// 몸을 숙이면 그 자리에 남아 머리 뒤로 가시처럼 늘어나므로, 바로 옆 꼭짓점과 같은 뼈에 붙인다.
        /// </summary>
        private static void MendHair(PlayerGutSystem gut, Transform hips)
        {
            foreach (SkinnedMeshRenderer r in gut.GetComponentsInChildren<SkinnedMeshRenderer>(true))
            {
                Mesh m = r.sharedMesh;
                if (m == null || !r.name.StartsWith("前侧", StringComparison.Ordinal) || !m.isReadable) continue;
                BoneWeight[] w = m.boneWeights;
                int hip = Array.IndexOf(r.bones, hips);
                int[] good = Enumerable.Range(0, w.Length).Where(i => w[i].boneIndex0 != hip).ToArray();
                if (good.Length == w.Length || good.Length < w.Length * 3 / 4) continue;
                Vector3[] v = m.vertices;
                for (int i = 0; i < w.Length; i++)
                {
                    if (w[i].boneIndex0 != hip) continue;
                    int near = good[0];
                    foreach (int g in good) if ((v[g] - v[i]).sqrMagnitude < (v[near] - v[i]).sqrMagnitude) near = g;
                    w[i] = w[near];
                }
                Mesh fixedMesh = Instantiate(m);
                fixedMesh.name = m.name;
                fixedMesh.boneWeights = w;
                r.sharedMesh = fixedMesh;
            }
        }

        private void Add(Transform t)
        {
            if (t != null && !_bones.Any(b => b.T == t)) _bones.Add(new Bone { T = t });
        }

        // ── 매 프레임 ─────────────────────────────────────────
        private void Update()
        {
            for (int i = 0; i < _bones.Count; i++) _bones[i].Restore();
            if (_faceOn) _face?.Restore();
        }

        private void LateUpdate()
        {
            HoldUrge h = HoldUrge.Instance;
            Bind(h.Gut);
            if (_rig == null) return;

            float dt = Time.deltaTime, level = h.Level;
            if (h.JoltCount != _seenJolt) { _seenJolt = h.JoltCount; _joltAge = 0f; _joltSize = h.JoltSize; }
            Active = level > 0f || _hold > 0.004f;
            if (!Active) { Finish(); return; }

            bool free = _anim.isActiveAndEnabled && h.Free;
            _allow = Mathf.MoveTowards(_allow, free ? 1f : 0f, dt / (free ? 0.3f : 0.12f));
            // 몸짓은 게이지보다 조금 앞서 커지고, 떨림과 표정은 막바지에 몰려온다
            Spring(ref _hold, ref _holdVel, Mathf.Pow(level, 0.8f), 1.5f, 1f, dt);
            _strain = Mathf.Lerp(_strain, h.Bursting ? 1f : Smooth(0.35f, 1f, level), 1f - Mathf.Exp(-4f * dt));
            _joltAge += dt;
            Sense(h, level, dt);

            float hold = Mathf.Clamp01(_hold) * _allow;
            float jolt = _joltSize * Smooth(0f, 0.08f, _joltAge) * (1f - Smooth(0.12f, 0.6f, _joltAge)) * _allow;
            Weight = hold;
            Face(level, jolt);
            Mood(level);
            if (hold > 0.001f)
            {
                for (int i = 0; i < _bones.Count; i++) _bones[i].Begin();
                Body(hold, jolt, h.Bursting);
                for (int i = 0; i < _bones.Count; i++) _bones[i].End();
            }
            // 다음 프레임의 보폭. 뛸 때는 발이 이미 잦으므로 덜 줄인다
            float gait = h.Actor != null && h.Actor.driver != null ? h.Actor.driver.GaitValue : 1f;
            float cut = gait < 2f ? Mathf.Lerp(0.5f, 0.3f, gait - 1f) : Mathf.Lerp(0.3f, 0.22f, gait - 2f);
            HoldGait.Stride = HoldGait.Works ? 1f - cut * hold * Smooth(0f, 1f, _walk) : 1f;
        }

        private void OnDisable()
        {
            for (int i = 0; i < _bones.Count; i++) _bones[i].Restore();
            Finish();
        }

        private void Finish()
        {
            ReleaseFace();
            foreach (CatEarMotionController e in _ears) if (e != null && _nextMood > 0f) e.ClearMood();
            foreach (TailSwingController t in _tails) if (t != null && _nextMood > 0f) t.ClearMood();
            Active = false;
            Weight = _hold = _holdVel = _strain = _nextMood = _walk = _arm[0] = _arm[1] = 0f;
            _joltAge = 9f;
            HoldGait.Stride = 1f;
        }

        /// <summary>서 있는지, 걷는지, 어느 쪽으로 가는지, 땅이 기울었는지, 손이 비었는지.</summary>
        private void Sense(HoldUrge h, float level, float dt)
        {
            bool still = true, ground = true, walk = false;
            LocomotionV2State loco = h.Loco;
            if (loco != null)
            {
                LocomotionV2State.Phase p = loco.CurrentPhase;
                still = p == LocomotionV2State.Phase.Idle || p == LocomotionV2State.Phase.IdleVariant;
                ground = !loco.IsAirborne && p != LocomotionV2State.Phase.JumpStart;
                walk = ground && p == LocomotionV2State.Phase.Loop;
            }
            _still = Mathf.MoveTowards(_still, still ? 1f : 0f, dt / 0.25f);
            _ground = Mathf.MoveTowards(_ground, ground ? 1f : 0f, dt / 0.12f);
            _walk = Mathf.MoveTowards(_walk, walk ? 1f : 0f, dt / 0.25f);

            Vector3 step = _rig.root.position - _lastRoot;
            _lastRoot = _rig.root.position;
            float along = new Vector2(step.x, step.z).magnitude, ease = 1f - Mathf.Exp(-8f * dt);
            bool moved = walk && along > 0.2f * dt && along < 0.5f;
            _slope = Mathf.Lerp(_slope, moved ? Mathf.Clamp(step.y / along, -0.8f, 0.8f) : 0f, ease);
            if (moved) _dir = Vector2.Lerp(_dir, new Vector2(Vector3.Dot(step, _rig.root.right), Vector3.Dot(step, _rig.root.forward)) / along, ease);

            // 손에 무기를 꺼내 들고 있으면 그 손은 원래 자세를 지킨다
            if (Time.frameCount % 15 == 0) _grips = _gut.GetComponentsInChildren<WeaponGripC>(false);
            bool right = false, both = false;
            foreach (WeaponGripC g in _grips)
                if (g != null && g.isActiveAndEnabled) { right = true; both |= g.isTwoHanded; }
            // 급할수록 배를 감싸는 시간이 길어진다. 왼손이 먼저 가고 막바지에는 두 손이 다 붙는다. 샐 때는 두 손으로 움켜쥔다
            bool clutch = _joltAge < 1.2f && _joltSize > 0.5f;
            float t = Time.time / 9f;
            bool l = clutch || Mathf.Repeat(t, 1f) < Smooth(0.08f, 0.42f, level), r = clutch || Mathf.Repeat(t + 0.4f, 1f) < Smooth(0.45f, 0.8f, level);
            _arm[0] = Mathf.MoveTowards(_arm[0], l && !both ? 1f : 0f, dt / 0.4f);
            _arm[1] = Mathf.MoveTowards(_arm[1], r && !right ? 1f : 0f, dt / 0.4f);
        }

        // ── 몸 ───────────────────────────────────────────────
        private readonly Vector3[] _footPos = new Vector3[2], _knee = new Vector3[2], _hip = new Vector3[2], _step = new Vector3[2];
        private readonly Quaternion[] _footRot = new Quaternion[2];
        private readonly float[] _toePitch = new float[2];
        private readonly Quaternion[,] _armBase = new Quaternion[2, 3];

        private void Body(float hold, float jolt, bool burst)
        {
            Transform root = _rig.root;
            Vector3 f = root.forward, r = root.right, u = root.up;
            float now = Time.time, leg = _rig.legLength, s = _strain, w = hold, still = _still, stand = still * _ground;
            for (int i = 0; i < 2; i++)
            {
                _footPos[i] = _rig.foot[i].position;
                _footRot[i] = _rig.foot[i].rotation;
                _knee[i] = _rig.lowerLeg[i].position;
                _hip[i] = _rig.upperLeg[i].position;
                // 평평하게 디뎠을 때 발목에서 본 발끝은 28도 아래에 있다. 거기서 얼마나 벗어났는지
                _toePitch[i] = _toe[i] == null ? 0f : 28f + Mathf.Asin(Mathf.Clamp(Vector3.Dot((_toe[i].position - _footPos[i]).normalized, u), -1f, 1f)) * Mathf.Rad2Deg;
            }

            float shake = (0.1f + 0.9f * s) * w + 0.8f * jolt + (burst ? 0.5f : 0f);         // 부들부들
            float tremble = Mathf.Sin(now * Tau * 13.7f) * shake, tremble2 = Mathf.Sin(now * Tau * 16.3f + 1.3f) * shake;
            float stomp = Mathf.Sin(now * Tau * 2.3f), stompW = Smooth(0.4f, 0.75f, s) * w * stand; // 발 동동
            float sway = Mathf.Sin(now * Tau * 0.8f) * w * still * (0.5f + 0.5f * s) * (1f - stompW); // 비비 꼬기

            // 골반: 낮추고 뒤로 빼되 발은 아래에서 다시 땅에 붙인다
            float drop = (hold * (0.04f + 0.05f * s) - 0.03f * jolt) * leg * _ground;
            float back = hold * (0.03f + 0.03f * s) * leg;
            _rig.hips.position += -u * drop - f * back + r * (sway * 0.016f + stomp * stompW * 0.014f + tremble * 0.0025f);
            Rot(_rig.hips, hold * 4f, r);

            // 상체: 배를 감싸듯 웅크린다. 새는 순간엔 등이 번쩍 펴졌다가 다시 숙여진다.
            // 달릴 때처럼 원래 동작이 이미 숙이고 있으면 그만큼 덜 숙인다
            Vector3 torso = _rig.chest.position - _rig.hips.position;
            float lean = Mathf.Atan2(Vector3.Dot(torso, f), Vector3.Dot(torso, u)) * Mathf.Rad2Deg;
            float bend = 1f - Smooth(12f, 38f, lean) * 0.85f;
            hold *= bend;
            Rot(_rig.spine, hold * (10f + 10f * s) - 11f * jolt, r);
            Rot(_rig.spine, sway * 4f + tremble2 * 0.9f, f);
            Rot(_rig.chest, hold * (8f + 6f * s) - 6f * jolt + tremble * 0.9f, r);
            Rot(_rig.chest, sway * 4f + stomp * stompW * 2.5f, u);
            if (_rig.neck != null) Rot(_rig.neck, hold * 2f, r);
            Rot(_rig.head, hold * (-17f + 7f * s) - (1f - bend) * w * 12f - 6f * jolt + tremble2 * 0.9f, r);
            Rot(_rig.head, Mathf.Sin(now * Tau * 3.1f) * 4f * Smooth(0.6f, 0.95f, s) * w - sway * 3f, u);
            for (int i = 0; i < 2; i++)
            {
                if (_shoulder[i] == null) continue;
                float side = i == 0 ? -1f : 1f;
                Rot(_shoulder[i], side * (hold * (7f + 5f * s) + 10f * jolt), f); // 으쓱
                Rot(_shoulder[i], -side * hold * 8f, u);                         // 앞으로 모으기
            }

            Legs(w, s, stomp, stompW, stand, f, r, u, leg);
            Arms(s, f, r, u);
        }

        private void Legs(float w, float s, float stomp, float stompW, float stand, Vector3 f, Vector3 r, Vector3 u, float leg)
        {
            if (_ground < 0.001f) return;
            // 종종걸음: 고관절 아래를 중심으로 이동 방향의 보폭을 줄인다. 그만큼 빨리 재생되므로 땅을 딛는 속도는 그대로다
            float cut = (1f - HoldGait.Stride) * 2f; // 0 = 원래 보폭, 1 = 절반
            float kx = 1f - 0.5f * cut * Mathf.Abs(_dir.x), kz = 1f - 0.5f * cut * Mathf.Abs(_dir.y), low = float.MaxValue;
            Vector3 o = _rig.root.position;
            for (int i = 0; i < 2; i++)
            {
                Vector3 p = _footPos[i] - o, h = _hip[i] - o;
                float x = Vector3.Dot(p, r), z = Vector3.Dot(p, f), hx = Vector3.Dot(h, r), hz = Vector3.Dot(h, f);
                float rise = Vector3.Dot(p, u) - Slope(x, z);
                low = Mathf.Min(low, rise);
                _step[i] = new Vector3(hx + (x - hx) * kx, rise, hz + (z - hz) * kz);
            }
            // 보폭이 줄면 두 발이 나란한 시간이 길어지므로 서로 겹치지 않게 살짝 벌린다
            float near = 1f - Smooth(0.2f, 0.4f, Mathf.Abs(_step[0].z - _step[1].z) / leg);
            float spread = Mathf.Max(0f, 0.14f * leg * near - (_step[1].x - _step[0].x)) * 0.5f * cut;
            for (int i = 0; i < 2; i++)
            {
                float side = i == 0 ? -1f : 1f, x = _step[i].x + side * spread, z = _step[i].z;
                float y = low + (_step[i].y - low) * (1f - 0.5f * cut) + Slope(x, z);
                float lift = Mathf.Max(0f, -side * stomp) * stompW;
                // 무릎을 안쪽으로 모은다
                float inward = w * (0.018f + 0.016f * s) * (0.35f + 0.65f * stand + 0.45f * _walk);
                Vector3 hip = _rig.upperLeg[i].position, foot = o + r * x + f * z + u * (y + lift * 0.075f * leg);
                // 무릎이 굽는 쪽은 원래 다리 선에서 본 그대로 옮긴다. 원래 무릎 위치를 그냥 쓰면 뒤로 쭉 뻗은 다리에서 무릎이 거꾸로 접힌다
                Vector3 hint = hip + Quaternion.FromToRotation(_footPos[i] - _hip[i], foot - hip) * (_knee[i] - _hip[i]) + (f * 0.06f * w * _ground - r * side * inward) * (leg / 0.6f);
                UndressBodyRig.Reach(_rig.upperLeg[i], _rig.lowerLeg[i], _rig.foot[i], foot, hint);
                // 보폭이 짧으면 발끝으로 크게 밀지 않으므로 발목도 덜 꺾는다
                float pitch = _toePitch[i] * 0.55f * cut;
                _rig.foot[i].rotation = Quaternion.AngleAxis(-side * w * (9f * stand + 7f * _walk), u) * Quaternion.AngleAxis(lift * 24f + pitch, r) * _footRot[i];
            }
        }

        /// <summary>비탈에서 몸 기준 (오른쪽 x, 앞 z) 자리의 땅 높이.</summary>
        private float Slope(float x, float z) => _slope * (x * _dir.x + z * _dir.y);

        private void Arms(float s, Vector3 f, Vector3 r, Vector3 u)
        {
            // 배의 위·앞 방향은 몸통이 기운 만큼 같이 기운다. 배 앞면은 옷까지 잰 값(골반뼈에서 8cm, 옆으로 완만하게 휨)을 쓴다.
            // 게임의 충돌체는 가운데가 비어 있어 손이 그 위를 지날 때 방향이 뒤집힌다.
            Vector3 torso = _rig.chest.position - _rig.hips.position, bu = torso.normalized, bf = Vector3.Cross(r, bu).normalized;
            float size = _rig.legLength / 0.6f;
            float squeeze = Mathf.Sin(Time.time * Tau * 0.7f) * (1f - s);  // 여유 있을 땐 배를 문지르고, 급해지면 꽉 움켜쥔다
            for (int i = 0; i < 2; i++)
            {
                float side = i == 0 ? -1f : 1f, k = _arm[i] * _allow;
                Transform upper = _rig.upperArm[i], lower = _rig.lowerArm[i], hand = _rig.hand[i];
                Quaternion upper0 = upper.localRotation, lower0 = lower.localRotation, hand0 = hand.localRotation;
                // 걸으며 흔들리는 팔에서 계산을 시작하면 팔뚝의 비틀림이 함께 튄다. 흔들림을 걸러 낸 팔에서 시작한다
                float follow = k < 0.001f ? 1f : 1f - Mathf.Exp(-1.2f * Time.deltaTime);
                _armBase[i, 0] = Quaternion.Slerp(_armBase[i, 0], upper0, follow);
                _armBase[i, 1] = Quaternion.Slerp(_armBase[i, 1], lower0, follow);
                _armBase[i, 2] = Quaternion.Slerp(_armBase[i, 2], hand0, follow);
                if (k < 0.001f) continue;
                upper.localRotation = _armBase[i, 0];
                lower.localRotation = _armBase[i, 1];
                hand.localRotation = _armBase[i, 2];

                // 배꼽 높이. 왼손이 안쪽, 오른손이 그 위에 겹친다
                float x = side * 0.022f + squeeze * 0.010f, y = (i == 0 ? 0.115f : 0.140f) + squeeze * 0.008f;
                Vector3 normal = (bf + r * (x * 5.5f)).normalized;
                Vector3 point = _rig.hips.position + (bu * y + r * x + bf * (0.081f - x * x * 2.8f)) * size;
                Vector3 finger = Vector3.ProjectOnPlane(-r * side * 0.9f - bu * 0.3f, normal).normalized;
                Vector3 wrist = point + normal * (i == 0 ? 0.012f : 0.026f) - finger * 0.045f;
                Vector3 elbow = upper.position + (r * side * 0.5f + f * 0.1f - u * 0.75f) * _rig.armReach;

                // 다 뻗은 팔에서 목표 위치를 조금씩 옮기면 팔꿈치가 홱 돈다. 완성 자세를 먼저 구하고 관절별로 섞는다
                UndressBodyRig.Reach(upper, lower, hand, Soft(upper.position, wrist, _rig.armReach), elbow);
                OrientHand(i, finger, -normal);
                float ease = Smooth(0f, 1f, k);
                upper.localRotation = Quaternion.Slerp(upper0, upper.localRotation, ease);
                lower.localRotation = Quaternion.Slerp(lower0, lower.localRotation, ease);
                hand.localRotation = Quaternion.Slerp(hand0, hand.localRotation, ease);
            }
        }

        /// <summary>목표가 팔 길이에 가까워질수록 조금씩 덜 뻗는다. 팔꿈치가 한순간에 쭉 펴지는 것을 막는다.</summary>
        private static Vector3 Soft(Vector3 shoulder, Vector3 target, float length)
        {
            Vector3 v = target - shoulder;
            float d = v.magnitude, free = length * 0.84f, rest = length * 0.13f;
            return d <= free ? target : shoulder + v / d * (free + rest * (1f - Mathf.Exp(-(d - free) / rest)));
        }

        private void OrientHand(int s, Vector3 fingerDir, Vector3 palmDir)
        {
            Transform hand = _rig.hand[s], index = _finger[s, 0], middle = _finger[s, 1], little = _finger[s, 2];
            if (index == null || middle == null || little == null) return;
            Vector3 along = middle.position - hand.position, across = index.position - little.position;
            Vector3 palm = s == 1 ? Vector3.Cross(along, across) : Vector3.Cross(across, along);
            Quaternion q = Quaternion.FromToRotation(along, fingerDir);
            Vector3 a = Vector3.ProjectOnPlane(q * palm, fingerDir), b = Vector3.ProjectOnPlane(palmDir, fingerDir);
            if (a.sqrMagnitude > 1e-10f && b.sqrMagnitude > 1e-10f)
                q = Quaternion.AngleAxis(Vector3.SignedAngle(a, b, fingerDir), fingerDir) * q;
            hand.rotation = q * hand.rotation;
        }

        // ── 표정, 귀, 꼬리 ─────────────────────────────────────
        private void Face(float level, float jolt)
        {
            // 급하지 않을 때는 원래 표정과 눈 깜빡임을 그대로 둔다. 대화 중에는 이야기 쪽 표정에 양보한다
            float w = Smooth(0.3f, 0.55f, level) * _allow;
            if (Mathf.Max(w, jolt) < 0.001f || NarrativeDirector.IsBusy) { ReleaseFace(); return; }
            if (!_faceOn)
            {
                if (_pet == null || _pet.faceSet == null) return;
                _charRig = CharacterRigC.Of(_gut.gameObject);
                if (_charRig != null) { _charRig.HoldBlink(this); if (_charRig.face.HasBake) _charRig.face.Snap(); }
                _face = new PettingFaceDriver(_gut.transform, _pet.faceSet);
                _faceOn = true;
            }
            float hard = Smooth(0.45f, 0.7f, _strain), sweat = Smooth(0.3f, 0.7f, _strain);
            _controls.Clear();
            // 여유: 볼을 부풀리고 버틴다 → 한계: > < 눈에 물결 입, 식은땀
            float easy = w * (1f - hard), blink = Mathf.Sin(Mathf.Clamp01(Mathf.Repeat(Time.time, 3.7f) / 0.16f) * Mathf.PI) * w;
            Put("cheekPuff", 0.85f * easy); Put("eyeBlinkLeft", Mathf.Max(0.45f * easy, blink)); Put("eyeBlinkRight", Mathf.Max(0.45f * easy, blink));
            Put("browDownLeft", 0.5f * easy); Put("browDownRight", 0.5f * easy);
            float tight = Mathf.Max(w * hard, jolt);
            Put("squeezeEyes", tight); Put("browDownLeft", 0.8f * tight); Put("browDownRight", 0.8f * tight);
            Put("biteWavy", 0.9f * tight);
            Put("blush", 0.35f * w + 0.3f * tight); Put("sweat", sweat * w);
            // 가장 센 표정 하나를 고르는 규칙이 다른 표정을 1로 올리므로, 옅어지는 중에는 규칙을 거친 뒤 비율을 다시 곱한다
            FaceExclusiveRule.Resolve(_controls, ref _exclusiveOn, ref _lidShapeOn, _scratch);
            if (_exclusiveOn != null)
            {
                _controls["biteWavy"] = 0.9f; _controls["blush"] = 0.65f; _controls["sweat"] = sweat;
                _controls["browDownLeft"] = _controls["browDownRight"] = 0.8f;
                foreach (string k in _controls.Keys.ToArray()) _controls[k] *= Mathf.Clamp01(Mathf.Max(w, jolt * 1.5f));
            }
            _face.Apply(_controls);
        }

        private void ReleaseFace()
        {
            if (!_faceOn) return;
            _faceOn = false;
            _face?.Restore();
            _face = null;
            if (_charRig != null) { _charRig.ReleaseBlink(this); _charRig.ResetFace(); }
            _exclusiveOn = _lidShapeOn = null;
        }

        private void Put(string control, float v)
        {
            float old;
            _controls.TryGetValue(control, out old);
            if (v > old) _controls[control] = Mathf.Min(1f, v);
        }

        private void Mood(float level)
        {
            if (level < 0.5f || _allow < 0.5f || Time.time < _nextMood) return;
            _nextMood = Time.time + 2f;
            foreach (CatEarMotionController e in _ears) if (e != null) e.SetMood(CatEarMotionController.EarMood.Scared, 2.6f);
            foreach (TailSwingController t in _tails) if (t != null) t.SetMood(TailSwingController.TailMood.Scared, 2.6f);
        }

        // ── 계산 도우미 ───────────────────────────────────────
        private static void Rot(Transform t, float degrees, Vector3 axis)
        {
            t.rotation = Quaternion.AngleAxis(degrees, axis) * t.rotation;
        }

        private static void Spring(ref float x, ref float v, float goal, float hz, float zeta, float dt)
        {
            float k = Tau * hz, step = Mathf.Min(dt, 0.05f) * 0.5f;
            for (int i = 0; i < 2; i++)
            {
                v += (-2f * zeta * k * v - k * k * (x - goal)) * step;
                x += v * step;
            }
        }

        private static float Smooth(float a, float b, float x)
        {
            float t = Mathf.Clamp01((x - a) / (b - a));
            return t * t * (3f - 2f * t);
        }
    }
}
