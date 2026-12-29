using System;
using System.Collections.Generic;
using System.Linq;
using Characters;
using HarmonyLib;
using Locomotion;
using Narrative;
using Petting;
using PlayerV2;
using SkillNotes;
using Undress;
using UnityEngine;

namespace YuhanMod
{
    /// <summary>
    /// 참는 동안의 몸짓과 표정. 새 애니메이션 파일 없이, 게임이 그 프레임에 만든 자세 위에 뼈 각도를 덧씌운다.
    /// 그래서 서 있을 때, 걸을 때, 뛸 때 모두 원래 동작과 자연스럽게 이어진다.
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

        /// <summary>지금 화면에 드러나는 정도(0~1). 자동 테스트에서도 쓴다.</summary>
        public float Weight { get; private set; }
        public bool Active { get; private set; }

        private PlayerGutSystem _gut;
        private Animator _anim;
        private V2Actor _v2;
        private PettableC _pet;
        private UndressBodyRig _rig;
        private CatEarMotionController[] _ears = new CatEarMotionController[0];
        private TailSwingController[] _tails = new TailSwingController[0];
        private WeaponGripC[] _grips = new WeaponGripC[0];
        private readonly List<Bone> _bones = new List<Bone>();
        private readonly Transform[] _shoulder = new Transform[2];
        private readonly Transform[,] _finger = new Transform[2, 3];

        private float _hold, _holdVel, _tired, _tiredVel, _allow = 1f, _strain, _joltAge = 9f, _still = 1f, _ground = 1f;
        private readonly float[] _arm = { 1f, 1f };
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

        // ── 기지개 같은 랜덤 대기 동작은 참는 동안 멈춘다 ──────────
        private static bool Mine(LocomotionV2State s)
        {
            HoldPose me = Instance;
            return me != null && me.Active && me._v2 != null && me._v2.Actions != null && me._v2.Actions.Locomotion == s;
        }

        private static bool IdleVariantsPrefix(LocomotionV2State __instance) => !Mine(__instance);

        private static void IdleVariantPrefix(LocomotionV2State __instance)
        {
            if (!Mine(__instance) || __instance.CurrentPhase != LocomotionV2State.Phase.IdleVariant) return;
            _stopTable.Invoke(__instance, null);
            _enterIdle.Invoke(__instance, new object[] { 0.25f, "가스 참기", false });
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
            _hold = _tired = 0f;
            if (gut == null) return;
            _anim = gut.GetComponentsInChildren<Animator>(true).FirstOrDefault(a => a.isHuman && a.gameObject == gut.gameObject)
                ?? gut.GetComponentsInChildren<Animator>(true).FirstOrDefault(a => a.isHuman && a.isActiveAndEnabled);
            UndressBodyRig rig = UndressBodyRig.Build(_anim);
            if (!rig.Valid) return;
            _v2 = gut.GetComponentInChildren<V2Actor>(true);
            _pet = gut.GetComponentInChildren<PettableC>(true);
            _ears = gut.GetComponentsInChildren<CatEarMotionController>(true);
            _tails = gut.GetComponentsInChildren<TailSwingController>(true);
            _shoulder[0] = _anim.GetBoneTransform(HumanBodyBones.LeftShoulder);
            _shoulder[1] = _anim.GetBoneTransform(HumanBodyBones.RightShoulder);
            for (int i = 0; i < 3; i++)
            {
                _finger[0, i] = _anim.GetBoneTransform(new[] { HumanBodyBones.LeftIndexProximal, HumanBodyBones.LeftMiddleProximal, HumanBodyBones.LeftLittleProximal }[i]);
                _finger[1, i] = _anim.GetBoneTransform(new[] { HumanBodyBones.RightIndexProximal, HumanBodyBones.RightMiddleProximal, HumanBodyBones.RightLittleProximal }[i]);
            }
            Add(rig.hips); Add(rig.spine); Add(rig.chest); Add(rig.neck); Add(rig.head);
            for (int i = 0; i < 2; i++)
            {
                Add(_shoulder[i]); Add(rig.upperArm[i]); Add(rig.lowerArm[i]); Add(rig.hand[i]);
                Add(rig.upperLeg[i]); Add(rig.lowerLeg[i]); Add(rig.foot[i]);
            }
            _rig = rig;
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
            HoldGas h = HoldGas.Instance;
            if (h == null) return;
            Bind(PlayerGutSystem.Player);
            if (_rig == null) return;

            float dt = Time.deltaTime;
            bool holding = h.Holding, tired = h.Exhausted && !holding;
            if (h.JoltCount != _seenJolt) { _seenJolt = h.JoltCount; _joltAge = 0f; }
            if (!holding && !tired && !Active) { _joltAge = 9f; return; }

            bool free = _anim.isActiveAndEnabled && CanPose();
            _allow = Mathf.MoveTowards(_allow, free ? 1f : 0f, dt / (free ? 0.3f : 0.12f));
            Spring(ref _hold, ref _holdVel, holding ? 1f : 0f, holding ? 2.8f : 1.7f, holding ? 0.6f : 1f, dt);
            Spring(ref _tired, ref _tiredVel, tired ? 1f : 0f, 1.5f, 1f, dt);
            _joltAge += dt;
            if (holding)
                _strain = Mathf.Lerp(_strain, Mathf.Clamp01((1f - h.Stamina / 100f) * 0.85f + _gut.UrgeNormalized * 0.3f), 1f - Mathf.Exp(-4f * dt));
            SenseMotion(dt);

            float hold = Mathf.Clamp(_hold, 0f, 1.2f) * _allow, rest = Mathf.Clamp01(_tired) * _allow, jolt = Smooth(0f, 0.08f, _joltAge) * (1f - Smooth(0.12f, 0.6f, _joltAge)) * _allow;
            Weight = Mathf.Clamp01(hold + rest);
            Active = holding || tired || _hold > 0.004f || _tired > 0.004f;
            if (!Active) { Finish(); return; }

            Face(hold, rest, jolt);
            Mood(holding, tired);
            if (Weight < 0.002f) return;
            for (int i = 0; i < _bones.Count; i++) _bones[i].Begin();
            Body(hold, rest, jolt, dt);
            for (int i = 0; i < _bones.Count; i++) _bones[i].End();
        }

        private void OnDisable()
        {
            for (int i = 0; i < _bones.Count; i++) _bones[i].Restore();
            Finish();
        }

        private void Finish()
        {
            if (_faceOn)
            {
                _faceOn = false;
                _face?.Restore();
                _face = null;
                if (_charRig != null) { _charRig.ReleaseBlink(this); _charRig.ResetFace(); }
                _exclusiveOn = _lidShapeOn = null;
            }
            if (Active)
            {
                foreach (CatEarMotionController e in _ears) if (e != null) e.ClearMood();
                foreach (TailSwingController t in _tails) if (t != null) t.ClearMood();
            }
            Active = false;
            Weight = _hold = _holdVel = _tired = _tiredVel = _strain = 0f;
            _joltAge = 9f;
            _nextMood = 0f;
        }

        /// <summary>공격, 구르기, 피격, 쓰러짐, 대화 장면 등에서는 원래 동작에 양보한다.</summary>
        private bool CanPose()
        {
            StatusC st = _gut.status;
            if (st != null && (st.dead || st.IsLyingDown || st.isBeingExecuted || st.isInHitStun)) return false;
            if (_v2 != null && _v2.IsActive)
            {
                if (_v2.Runner.Current != _v2.Actions.Locomotion) return false;
                LocomotionAnimDriver d = _v2.driver;
                if (d != null)
                    for (int i = 1; i <= 3; i++)
                    {
                        LocomotionLayerPlayer l = d.Layer(i);
                        if (l != null && l.Playing) return false;
                    }
            }
            if (_pet != null && _pet.IsBeingPetted) return false;
            if (SkillNoteCasting.IsCasting(_gut.gameObject)) return false;
            return !(StoryCinePlayer.Exists && StoryCinePlayer.Instance.InSession);
        }

        private void SenseMotion(float dt)
        {
            bool still = true, ground = true;
            LocomotionV2State loco = _v2 != null && _v2.Actions != null ? _v2.Actions.Locomotion : null;
            if (loco != null)
            {
                LocomotionV2State.Phase p = loco.CurrentPhase;
                still = p == LocomotionV2State.Phase.Idle || p == LocomotionV2State.Phase.IdleVariant;
                ground = !loco.IsAirborne && p != LocomotionV2State.Phase.JumpStart;
            }
            _still = Mathf.MoveTowards(_still, still ? 1f : 0f, dt / 0.25f);
            _ground = Mathf.MoveTowards(_ground, ground ? 1f : 0f, dt / 0.12f);
            // 손에 무기를 꺼내 들고 있으면 그 손은 원래 자세를 지킨다.
            if (Time.frameCount % 15 == 0) _grips = _gut.GetComponentsInChildren<WeaponGripC>(false);
            bool right = false, both = false;
            foreach (WeaponGripC g in _grips)
                if (g != null && g.isActiveAndEnabled) { right = true; both |= g.isTwoHanded; }
            _arm[0] = Mathf.MoveTowards(_arm[0], both ? 0f : 1f, dt / 0.25f);
            _arm[1] = Mathf.MoveTowards(_arm[1], right ? 0f : 1f, dt / 0.25f);
        }

        // ── 몸 ───────────────────────────────────────────────
        private readonly Vector3[] _footPos = new Vector3[2], _knee = new Vector3[2];
        private readonly Quaternion[] _footRot = new Quaternion[2];

        private void Body(float hold, float rest, float jolt, float dt)
        {
            Transform root = _rig.root;
            Vector3 f = root.forward, r = root.right, u = root.up;
            float now = Time.time, leg = _rig.legLength, s = _strain;
            float w = Mathf.Clamp01(hold), still = _still, stand = still * _ground;
            for (int i = 0; i < 2; i++)
            {
                _footPos[i] = _rig.foot[i].position;
                _footRot[i] = _rig.foot[i].rotation;
                _knee[i] = _rig.lowerLeg[i].position;
            }

            float shake = (0.3f + 0.7f * s) * w + 0.8f * jolt;                       // 부들부들
            float tremble = Mathf.Sin(now * Tau * 13.7f) * shake, tremble2 = Mathf.Sin(now * Tau * 16.3f + 1.3f) * shake;
            float stomp = Mathf.Sin(now * Tau * 2.3f), stompW = Smooth(0.4f, 0.75f, s) * w * stand; // 발 동동
            float sway = Mathf.Sin(now * Tau * 0.8f) * w * still * (0.5f + 0.5f * s) * (1f - stompW); // 비비 꼬기
            float breath = Mathf.Sin(now * Tau * 1.15f) * rest;                        // 헉헉

            // 골반: 낮추고 뒤로 빼되 발은 아래에서 원래 자리에 다시 붙인다
            float drop = (hold * (0.04f + 0.05f * s) + rest * 0.10f * still - 0.03f * jolt) * leg * _ground;
            float back = (hold * (0.03f + 0.03f * s) + rest * 0.13f * still) * leg;
            _rig.hips.position += -u * drop - f * back + r * (sway * 0.016f + stomp * stompW * 0.014f + tremble * 0.0025f);
            Rot(_rig.hips, hold * 4f + rest * 8f * still, r);

            // 상체: 배를 감싸듯 웅크린다. 새려는 순간엔 등이 번쩍 펴졌다가 다시 숙여진다.
            // 달릴 때처럼 원래 동작이 이미 숙이고 있으면 그만큼 덜 숙인다
            Vector3 torso = _rig.chest.position - _rig.hips.position;
            float lean = Mathf.Atan2(Vector3.Dot(torso, f), Vector3.Dot(torso, u)) * Mathf.Rad2Deg;
            float bend = 1f - Smooth(12f, 38f, lean) * 0.85f;
            hold *= bend;
            Rot(_rig.spine, hold * (10f + 10f * s) + rest * (6f + 18f * still) - 11f * jolt, r);
            Rot(_rig.spine, sway * 4f + tremble2 * 0.9f, f);
            Rot(_rig.chest, hold * (8f + 6f * s) + rest * (4f + 10f * still) + breath * 2.5f - 6f * jolt + tremble * 0.9f, r);
            Rot(_rig.chest, sway * 4f + stomp * stompW * 2.5f, u);
            if (_rig.neck != null) Rot(_rig.neck, hold * 2f + rest * 3f, r);
            Rot(_rig.head, hold * (-17f + 7f * s) - (1f - bend) * w * 12f - rest * (4f + 18f * still) - breath * 2.5f - 6f * jolt + tremble2 * 0.9f, r);
            Rot(_rig.head, Mathf.Sin(now * Tau * 3.1f) * 4f * Smooth(0.6f, 0.95f, s) * w - sway * 3f, u);
            for (int i = 0; i < 2; i++)
            {
                if (_shoulder[i] == null) continue;
                float side = i == 0 ? -1f : 1f;
                Rot(_shoulder[i], side * (hold * (7f + 5f * s) + rest * 4f + breath * 4f + 10f * jolt), f); // 으쓱
                Rot(_shoulder[i], -side * hold * 8f, u);                                                       // 앞으로 모으기
            }

            Legs(w, rest, s, stomp, stompW, stand, f, r, u, leg);
            Arms(w, rest * still, s, f, r, u);
        }

        private void Legs(float w, float rest, float s, float stomp, float stompW, float stand, Vector3 f, Vector3 r, Vector3 u, float leg)
        {
            float on = Mathf.Clamp01(w + rest) * _ground;
            if (on < 0.001f) return;
            for (int i = 0; i < 2; i++)
            {
                float side = i == 0 ? -1f : 1f;
                float lift = Mathf.Max(0f, -side * stomp) * stompW;
                // 무릎을 안쪽으로 모은다(걷는 중에는 조금만)
                float inward = w * (0.018f + 0.016f * s) * (0.35f + 0.65f * stand) - rest * 0.05f * stand;
                Vector3 hint = _knee[i] + (f * 0.06f * on - r * side * inward) * (leg / 0.6f);
                UndressBodyRig.Reach(_rig.upperLeg[i], _rig.lowerLeg[i], _rig.foot[i], _footPos[i] + u * (lift * 0.075f * leg), hint);
                _rig.foot[i].rotation = Quaternion.AngleAxis(-side * 9f * w * stand, u) * Quaternion.AngleAxis(lift * 24f, r) * _footRot[i];
            }
        }

        private void Arms(float w, float rest, float s, Vector3 f, Vector3 r, Vector3 u)
        {
            float on = Mathf.Clamp01(w + rest);
            if (on < 0.001f) return;
            float toKnee = rest / (w + rest);
            // 배의 위·앞 방향은 몸통이 기운 만큼 같이 기운다. 배 앞면은 옷까지 잰 값(골반뼈에서 8cm, 옆으로 완만하게 휨)을 쓴다.
            // 게임의 충돌체는 가운데가 비어 있어 손이 그 위를 지날 때 방향이 뒤집힌다.
            Vector3 torso = _rig.chest.position - _rig.hips.position, bu = torso.normalized, bf = Vector3.Cross(r, bu).normalized;
            float size = _rig.legLength / 0.6f;
            float squeeze = Mathf.Sin(Time.time * Tau * 0.7f) * (1f - s);  // 여유 있을 땐 배를 문지르고, 급해지면 꽉 움켜쥔다
            for (int i = 0; i < 2; i++)
            {
                float side = i == 0 ? -1f : 1f, k = on * _arm[i];
                if (k < 0.001f) continue;
                Transform upper = _rig.upperArm[i], lower = _rig.lowerArm[i], hand = _rig.hand[i];
                Quaternion upper0 = upper.localRotation, lower0 = lower.localRotation, hand0 = hand.localRotation;

                // 배: 배꼽 높이. 왼손이 안쪽, 오른손이 그 위에 겹친다
                float x = side * 0.022f + squeeze * 0.010f, y = (i == 0 ? 0.115f : 0.140f) + squeeze * 0.008f;
                Vector3 normal = (bf + r * (x * 5.5f)).normalized;
                Vector3 point = _rig.hips.position + (bu * y + r * x + bf * (0.081f - x * x * 2.8f)) * size;
                Vector3 finger = Vector3.ProjectOnPlane(-r * side * 0.9f - bu * 0.3f, normal).normalized;
                Vector3 wrist = point + normal * (i == 0 ? 0.012f : 0.026f) - finger * 0.045f;
                Vector3 palm = -normal;
                Vector3 elbow = upper.position + (r * side * 0.5f + f * 0.1f - u * 0.75f) * _rig.armReach;

                if (toKnee > 0.001f)
                {
                    // 지침: 허벅지 아래를 짚고 헐떡인다
                    Vector3 knee = _rig.lowerLeg[i].position, thigh = (_rig.upperLeg[i].position - knee).normalized;
                    Vector3 kn = Vector3.ProjectOnPlane(f + u * 0.6f, thigh).normalized;
                    Vector3 kf = (-thigh * 0.9f - r * side * 0.25f).normalized;
                    float e = Smooth(0f, 1f, toKnee);
                    wrist = Vector3.Lerp(wrist, knee + thigh * 0.125f + kn * 0.072f - kf * 0.03f + r * side * 0.012f, e) + r * side * (0.09f * Mathf.Sin(e * Mathf.PI)); // 가운데를 가로지르지 않게 벌려서 내린다
                    finger = Vector3.Slerp(finger, kf, e);
                    palm = Vector3.Slerp(palm, -kn, e);
                    elbow = Vector3.Lerp(elbow, upper.position + (r * side * 0.7f - f * 0.35f - u * 0.6f) * _rig.armReach, e);
                }
                // 다 뻗은 팔에서 목표 위치를 조금씩 옮기면 팔꿈치가 홱 돈다. 완성 자세를 먼저 구하고 관절별로 섞는다
                UndressBodyRig.Reach(upper, lower, hand, Soft(upper.position, wrist, _rig.armReach), elbow);
                OrientHand(i, finger, palm);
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
        private void Face(float hold, float rest, float jolt)
        {
            if (!_faceOn)
            {
                if (_pet == null || _pet.faceSet == null) return;
                _charRig = CharacterRigC.Of(_gut.gameObject);
                if (_charRig != null) { _charRig.HoldBlink(this); if (_charRig.face.HasBake) _charRig.face.Snap(); }
                _face = new PettingFaceDriver(_gut.transform, _pet.faceSet);
                _faceOn = true;
            }
            float w = Mathf.Clamp01(hold), hard = Smooth(0.45f, 0.7f, _strain), t = Time.time;
            _controls.Clear();
            // 여유: 볼을 부풀리고 버틴다 → 한계: > < 눈에 물결 입, 식은땀
            float easy = w * (1f - hard);
            Put("cheekPuff", 0.85f * easy); Put("eyeBlinkLeft", 0.45f * easy); Put("eyeBlinkRight", 0.45f * easy);
            Put("browDownLeft", 0.5f * easy); Put("browDownRight", 0.5f * easy);
            float tight = Mathf.Max(w * hard, jolt * w);
            Put("squeezeEyes", tight); Put("browDownLeft", 0.8f * tight); Put("browDownRight", 0.8f * tight);
            Put("biteWavy", 0.9f * tight);
            Put("blush", 0.35f * w + 0.3f * tight); Put("sweat", Smooth(0.3f, 0.7f, _strain) * w);
            // 지침: 풀린 눈, 헉헉거리는 입
            Put("relaxEyes", 0.7f * rest); Put("browInnerUp", 0.45f * rest); Put("blush", 0.45f * rest); Put("sweat", 0.7f * rest);
            Put("openZeroSmall", rest * (0.35f + 0.35f * Mathf.Sin(t * Tau * 1.15f)));
            // 가장 센 표정 하나를 고르는 규칙이 다른 표정을 1로 올리므로, 옅어지는 중에는 규칙을 거친 뒤 비율을 다시 곱한다
            FaceExclusiveRule.Resolve(_controls, ref _exclusiveOn, ref _lidShapeOn, _scratch);
            if (_exclusiveOn != null)
            {
                _controls["biteWavy"] = 0.9f; _controls["blush"] = 0.65f; _controls["sweat"] = Smooth(0.3f, 0.7f, _strain);
                _controls["browDownLeft"] = _controls["browDownRight"] = 0.8f;
                foreach (string k in _controls.Keys.ToArray()) _controls[k] *= _allow * Mathf.Clamp01(_hold * 1.5f);
            }
            _face.Apply(_controls);
        }

        private void Put(string control, float v)
        {
            float old;
            _controls.TryGetValue(control, out old);
            if (v > old) _controls[control] = Mathf.Min(1f, v);
        }

        private void Mood(bool holding, bool tired)
        {
            if (Time.time < _nextMood || !(holding || tired)) return;
            _nextMood = Time.time + 2f;
            foreach (CatEarMotionController e in _ears)
                if (e != null) e.SetMood(tired ? CatEarMotionController.EarMood.Sleepy : CatEarMotionController.EarMood.Scared, 2.6f);
            foreach (TailSwingController t in _tails)
                if (t != null) t.SetMood(tired ? TailSwingController.TailMood.Sleepy : TailSwingController.TailMood.Scared, 2.6f);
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
