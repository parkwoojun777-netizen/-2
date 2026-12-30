using System;
using System.Collections;
using System.Collections.Generic;
using FR;
using HarmonyLib;
using Narrative;
using PlayerFSM;
using UnityEngine;

namespace YuhanMod
{
    /// <summary>
    /// 밭 옆의 오두막 화장실. E를 누르면 걸어 들어가고, 문이 닫힌 동안에는 안이 보이지 않는다.
    /// 나오면 배설 게이지와 배탈이 비워져 있고 거름을 얻는다. 실수한 뒤에는 씻으러 갈 수도 있다.
    /// </summary>
    internal sealed class Privy : MonoBehaviour
    {
        private const float Open = 105f, Least = 15f; // 문이 열리는 각도, 볼일을 볼 만한 게이지(%)
        private static readonly Vector3 Front = new Vector3(0f, 0f, 1.55f), Inside = new Vector3(0f, 0.13f, -0.02f);

        /// <summary>화장실에 들어가고 나오는 동안. 참기와 몬스터가 기다려 준다.</summary>
        public static bool Busy => _me != null && _me._busy;
        public static event Action<bool, bool> Left; // 배탈이 나았으면, 씻었으면 true

        private static Privy _me;
        private static readonly Action<bool> SetAutoWalk = (Action<bool>)Delegate.CreateDelegate(typeof(Action<bool>), AccessTools.PropertySetter(typeof(StoryAutoWalk), "Active"));

        private readonly List<Renderer> _hidden = new List<Renderer>();
        private Transform _door, _who;
        private BoxCollider _doorWall;
        private Usable _use;
        private PlayerInputHandler _input;
        private PlayerInputHandler.MoveOverrideFn _drive;
        private Camera _cam;
        private Vector3 _dir, _start, _camAt, _fromAt, _toAt;
        private Quaternion _camTurn, _fromTurn, _toTurn;
        private float _camFov, _fromFov, _toFov, _blend = 1f, _seconds = 0.6f, _doorNow, _nextCheck;
        private bool _busy, _dark, _wasTalking;

        public static void Install()
        {
            World.Opened += () =>
            {
                GameObject hut = new GameObject("YuhanMod.Privy");
                Vector3 at = World.Ground(-135.2f, -47.9f);
                foreach (Vector2 c in new[] { new Vector2(-0.6f, -0.6f), new Vector2(0.6f, -0.6f), new Vector2(-0.6f, 0.6f), new Vector2(0.6f, 0.6f) })
                    at.y = Mathf.Min(at.y, World.Ground(at.x + c.x, at.z + c.y).y); // 비탈에서도 바닥이 뜨지 않게
                hut.transform.SetPositionAndRotation(at, Quaternion.Euler(0f, 220f, 0f));
                _me = hut.AddComponent<Privy>();
            };
        }

        private void Awake()
        {
            Art.Make("privy", Art.Solid, transform);
            _door = Art.Make("privy_door", Art.Solid, transform, new Vector3(0.375f, 0.12f, 0.625f)).transform;
            // 바닥, 디딤돌, 벽, 지붕, 문
            Wall(transform, 0f, 0f, 0f, 1.3f, 0.25f, 1.25f).gameObject.AddComponent<GroundMaterial>().groundType = GroundType.Wood;
            Wall(transform, 0f, 0.02f, 0.92f, 0.8f, 0.1f, 0.4f);
            Wall(transform, 0f, 1f, -0.62f, 1.3f, 2f, 0.08f);
            Wall(transform, -0.65f, 1f, 0f, 0.08f, 2f, 1.25f);
            Wall(transform, 0.65f, 1f, 0f, 0.08f, 2f, 1.25f);
            Wall(transform, -0.52f, 1f, 0.62f, 0.27f, 2.1f, 0.08f);
            Wall(transform, 0.52f, 1f, 0.62f, 0.27f, 2.1f, 0.08f);
            Wall(transform, 0f, 1.95f, 0.62f, 0.78f, 0.34f, 0.08f);
            Wall(transform, 0f, 2.08f, 0f, 1.66f, 0.1f, 1.7f);
            _doorWall = Wall(_door, -0.375f, 0.79f, 0f, 0.75f, 1.58f, 0.05f);

            GameObject spot = new GameObject("쓰는 자리");
            spot.transform.SetParent(transform, false);
            spot.transform.localPosition = new Vector3(0f, 0f, 1.35f);
            _use = spot.AddComponent<Usable>();
            _use.Radius = 1.4f;
            _use.Use = Use;
        }

        private static BoxCollider Wall(Transform parent, float x, float y, float z, float w, float h, float d)
        {
            GameObject go = new GameObject("벽") { layer = 11 }; // 게임의 "房屋"(집) 층
            go.transform.SetParent(parent, false);
            BoxCollider c = go.AddComponent<BoxCollider>();
            c.center = new Vector3(x, y, z);
            c.size = new Vector3(w, h, d);
            return c;
        }

        private void Update()
        {
            GameObject player = PlayerRuntimeHub.Player;
            if (player == null || _busy) return;
            if (Time.time >= _nextCheck)
            {
                _nextCheck = Time.time + 0.3f;
                _use.Label = PlayerCombatStateC.isInCombat || HoldUrge.InTutorial ? null : Accident.Dirty && !Need(PlayerGutSystem.Player) ? "씻기" : "화장실 가기";
            }
            // 안에 있을 때 저장했다가 불러오면 갇히므로, 안에 누가 있으면 문이 저절로 열린다
            Vector3 p = transform.InverseTransformPoint(player.transform.position);
            bool near = Mathf.Abs(p.x) < 0.7f && Mathf.Abs(p.y) < 2f && p.z > -0.7f && p.z < (_doorNow > 0f ? 1.3f : 0.6f);
            float goal = near ? Open : 0f;
            if (_doorNow != goal) Door(Mathf.MoveTowards(_doorNow, goal, Time.deltaTime * 260f));
        }

        private void Door(float angle)
        {
            _doorNow = angle;
            _door.localRotation = Quaternion.Euler(0f, angle, 0f);
            _doorWall.enabled = angle < 1f; // 열리는 문이 사람을 밀어내지 않게 한다
        }

        public static bool Ill(PlayerGutSystem gut)
        {
            BadStomachC sick = gut.GetComponent<BadStomachC>();
            return sick != null && sick.Layers > 0;
        }

        /// <summary>볼일을 볼 만큼 급하거나 배가 아픈지.</summary>
        private static bool Need(PlayerGutSystem gut) => gut != null && (gut.UrgeNormalized * 100f >= Least || Ill(gut));

        private void Use()
        {
            PlayerGutSystem gut = PlayerGutSystem.Player;
            if (gut == null || _busy) return;
            if (!Need(gut) && !Accident.Dirty) { HeadText.Show("지금은 안 가도 괜찮아."); return; }
            StartCoroutine(Visit(gut));
        }

        private IEnumerator Visit(PlayerGutSystem gut)
        {
            Begin(gut);
            float need = gut.UrgeNormalized;
            bool ill = Ill(gut), went = Need(gut), washed = Accident.Dirty;
            Look(Camera(), 0.6f);
            yield return Walk(Front, 3f);
            Sound.Play("문 열기", _door.position, 0.8f);
            yield return Swing(Open, 0.45f);
            yield return Walk(Inside, 3f);
            _dir = Vector3.zero;
            yield return Swing(0f, 0.3f);
            Sound.Play("문 닫기", _door.position);
            Hide(true);
            Place(Inside);
            gut.ClearUrge();
            if (ill) gut.GetComponent<BadStomachC>().ClearAll("화장실");
            Accident.Wash();
            yield return new WaitForSeconds(Mathf.Lerp(1f, 2f, need));
            Sound.Play("물 내리기", transform.position + Vector3.up, 0.8f);
            yield return new WaitForSeconds(1.5f);
            Hide(false);
            Sound.Play("문 열기", _door.position, 0.8f);
            yield return Swing(Open, 0.45f);
            yield return Walk(Front, 3f);
            _dir = Vector3.zero;
            // 게임 카메라가 있던 자리로 되돌아간다. 그사이 움직인 만큼 옮겨 준다
            _toAt = _camAt + (_who.position - _start);
            Look(new Pose(_toAt, _camTurn), 0.6f, _camFov);
            yield return Swing(0f, 0.4f);
            Sound.Play("문 닫기", _door.position, 0.8f);
            while (_blend < 1f) yield return null;
            End();
            int n = Mathf.RoundToInt(Extras.ToiletFertilizer);
            PlayerDefecation own = gut.GetComponent<PlayerDefecation>();
            if (!went) HeadText.Show("깨끗하게 씻었다!", 2.5f);
            else if (n > 0 && own != null && own.fertilizerItem != null)
            {
                World.Give(own.fertilizerItem, n, gut.transform.position);
                HeadText.Show(own.fertilizerItem.GetLocalizedName() + " " + n + "개를 얻었다!", 2.5f);
            }
            if (Left != null) Left(ill, washed);
        }

        /// <summary>게임이 이야기 중에 캐릭터를 저절로 걷게 할 때와 같은 방법으로 걷게 하고, 그동안 다른 조작은 받지 않는다.</summary>
        private void Begin(PlayerGutSystem gut)
        {
            _busy = true;
            _use.Label = null;
            _who = gut.transform;
            _start = _who.position;
            _wasTalking = GlobalConditionC.interacting;
            GlobalConditionC.interacting = true;
            IPlayerActionHost host = PlayerActionHost.Of(gut.gameObject);
            _input = host != null ? host.HumanInput : null;
            _drive = Drive;
            if (_input != null) _input.MoveOverride = _drive;
            SetAutoWalk(true);
            _cam = StoryCameraGate.MainCamera;
            if (_cam != null)
            {
                _camAt = _cam.transform.position;
                _camTurn = _cam.transform.rotation;
                _camFov = _cam.fieldOfView;
                StoryCameraGate.Acquire(this);
            }
        }

        /// <summary>끝났을 때와 도중에 끊겼을 때 모두 원래대로 되돌린다.</summary>
        private void End()
        {
            if (!_busy) return;
            _busy = false;
            _dir = Vector3.zero;
            Hide(false);
            if (_input != null && _input.MoveOverride == _drive) _input.MoveOverride = null;
            SetAutoWalk(false);
            GlobalConditionC.interacting = _wasTalking;
            if (_cam != null)
            {
                if (StoryCameraGate.Owner == (object)this) _cam.fieldOfView = _camFov;
                StoryCameraGate.Release(this);
            }
        }

        private void OnDisable()
        {
            StopAllCoroutines();
            End();
        }

        private bool Drive(out Vector3 world, out bool run)
        {
            world = _dir;
            run = false;
            return true;
        }

        private IEnumerator Walk(Vector3 local, float limit)
        {
            Vector3 to = transform.TransformPoint(local), last = Vector3.positiveInfinity;
            for (float t = 0f, stuck = 0f; t < limit && stuck < 0.6f; t += Time.deltaTime)
            {
                Vector3 d = to - _who.position;
                d.y = 0f;
                if (d.magnitude < 0.25f) break;
                _dir = d.normalized;
                stuck = (_who.position - last).sqrMagnitude < 1e-6f ? stuck + Time.deltaTime : 0f;
                last = _who.position;
                yield return null;
            }
            _dir = Vector3.zero;
        }

        private IEnumerator Swing(float goal, float seconds)
        {
            float from = _doorNow;
            for (float t = 0f; t < 1f; )
            {
                t = Mathf.Min(1f, t + Time.deltaTime / seconds);
                Door(Mathf.Lerp(from, goal, Mathf.SmoothStep(0f, 1f, t)));
                yield return null;
            }
        }

        /// <summary>안에서는 문 쪽을 보고 서 있는다. 나올 때 바로 걸어 나온다.</summary>
        private void Place(Vector3 local)
        {
            CharacterController body = _who.GetComponent<CharacterController>();
            if (body != null) body.enabled = false;
            _who.SetPositionAndRotation(transform.TransformPoint(local), transform.rotation);
            if (body != null) body.enabled = true;
        }

        private void Hide(bool on)
        {
            _dark = on;
            if (on)
            {
                foreach (Renderer r in _who.GetComponentsInChildren<Renderer>(true))
                    if (!r.forceRenderingOff) { r.forceRenderingOff = true; _hidden.Add(r); }
            }
            else
            {
                foreach (Renderer r in _hidden)
                    if (r != null) r.forceRenderingOff = false;
                _hidden.Clear();
            }
        }

        // ── 화면 ─────────────────────────────────────────────
        /// <summary>문이 정면으로 보이는 자리. 나무 같은 것이 가리면 반대쪽에서 본다.</summary>
        private Pose Camera()
        {
            Vector3 at = Vector3.zero, door = transform.TransformPoint(new Vector3(0f, 1.05f, 0.7f));
            foreach (float side in new[] { 1.5f, -1.5f, 0f })
            {
                at = transform.TransformPoint(new Vector3(side, 1.75f, 4.9f));
                at.y = Mathf.Max(at.y, World.Ground(at.x, at.z).y + 1.2f);
                RaycastHit hit;
                if (!Physics.Linecast(at, door + transform.forward * 0.1f, out hit, ~0, QueryTriggerInteraction.Ignore) || hit.transform.IsChildOf(_who)) break;
            }
            return new Pose(at, Quaternion.LookRotation(door - at));
        }

        private void Look(Pose to, float seconds, float fov = 42f)
        {
            if (_cam == null) return;
            _fromAt = _cam.transform.position;
            _fromTurn = _cam.transform.rotation;
            _fromFov = _cam.fieldOfView;
            _toAt = to.position;
            _toTurn = to.rotation;
            _toFov = fov;
            _blend = 0f;
            _seconds = seconds;
        }

        private void LateUpdate()
        {
            if (!_busy) return;
            if (StoryGate.CinematicActive || (PlayerRuntimeHub.Status != null && PlayerRuntimeHub.Status.dead)) { Abort(); return; }
            if (_cam == null || StoryCameraGate.Owner != (object)this) return;
            _blend = Mathf.Min(1f, _blend + Time.deltaTime / _seconds);
            float t = Mathf.SmoothStep(0f, 1f, _blend);
            _cam.transform.SetPositionAndRotation(Vector3.Lerp(_fromAt, _toAt, t), Quaternion.Slerp(_fromTurn, _toTurn, t));
            _cam.fieldOfView = Mathf.Lerp(_fromFov, _toFov, t);
        }

        /// <summary>이야기 장면이 끼어들거나 쓰러지면 문 앞으로 내보내고 그만둔다.</summary>
        private void Abort()
        {
            StopAllCoroutines();
            if (_dark) Place(Front);
            End();
        }
    }
}
