using System.Collections.Generic;
using Combat.Stench;
using UnityEngine;

namespace YuhanMod
{
    /// <summary>
    /// 몬스터 한 마리의 생각과 움직임. 체력과 맞는 것은 게임의 StatusC가 맡으므로 주먹, 무기, 가스가 모두 통한다.
    /// 게임의 "쓰러뜨린 뒤 마무리" 연출은 쓰러지는 적에게만 되는데, 이 몬스터들은 쓰러지지 않고 바로 터져 사라진다.
    /// </summary>
    internal sealed class Mob : MonoBehaviour
    {
        private enum State { Idle, Notice, Chase, Windup, Strike, Rest, Dizzy, Leave, Dead }

        public static readonly List<Mob> All = new List<Mob>();
        private static readonly Dictionary<Color, Material> Skins = new Dictionary<Color, Material>();
        private static Material _white, _gold;

        public Kind Kind { get; private set; }
        public bool Angry => _state >= State.Notice && _state <= State.Dizzy;

        private StatusC _st;
        private StenchMeterC _smell;
        private CharacterController _cc;
        private Transform _body, _ball, _bang, _stars, _footL, _footR;
        private Renderer[] _parts;
        private Material[] _skins;
        private Vector3 _home, _to, _go, _aim, _knock;
        private Crops.Crop _loot; // 지니고 다니는 새 작물. null이면 감자
        private State _state;
        private int _hp;
        private float _time, _wait, _fall, _air = -1f, _airTime, _hopRest, _jump, _squash, _squashSpeed, _flash, _step, _next, _tilt, _ready, _path, _age;
        private bool _struck, _blocked;

        public static Mob Make(Kind kind, Vector3 at, Vector3 home)
        {
            GameObject go = new GameObject(kind.Name) { tag = "Enemy", layer = 7 };
            go.SetActive(false); // 값을 다 채운 뒤에 깨운다
            go.transform.SetPositionAndRotation(at, Quaternion.Euler(0f, Random.Range(0f, 360f), 0f));
            bool ball = kind.Attack == Move.Roll, mush = kind.Attack == Move.Butt;
            CharacterController cc = go.AddComponent<CharacterController>();
            cc.radius = (ball ? 0.36f : mush ? 0.3f : 0.46f) * kind.Size;
            cc.height = Mathf.Max(cc.radius * 2f, (ball ? 0.72f : mush ? 0.8f : 0.7f) * kind.Size);
            cc.center = new Vector3(0f, cc.height / 2f + 0.03f, 0f);
            cc.skinWidth = 0.03f;
            cc.stepOffset = Mathf.Min(0.3f, cc.height * 0.6f);
            cc.slopeLimit = 55f;
            cc.excludeLayers = 1 << go.layer; // 몬스터끼리 부딪히면 서로의 머리 위로 올라타므로, 부딪히는 대신 Aside로 비켜난다

            StatusC st = go.AddComponent<StatusC>();
            st.characterRole = CharacterRole.Enemy;
            st.characterName = kind.Name;
            st.maxHealth = st.totalMaxHealth = st.health = kind.Health;
            st.knockdownThresholdsPercent = new float[0]; // 쓰러지지 않는다
            st.useRagdollOnKnockdown = false;
            st.hitStunDuration = 0.35f;
            st.hitKnockbackForce = kind.Size > 2f ? 0.1f : 0.8f;
            st.minVisibleKnockback = kind.Size > 2f ? 0.1f : 0.8f;
            st.normalDeathWaitTime = 0.6f;
            st.corpseLingerSeconds = st.corpseDissolveSeconds = 0f;
            st.cashDropMin = kind.Cash / 2;
            st.cashDropMax = kind.Cash;
            for (int i = 0; i < st.elementEffective.Length; i++) st.elementEffective[i] = new StatusC.elem();
            st.statusResist = new Resist();
            st.eqResist = new Resist();
            st.totalResist = new Resist();
            st.hiddenStatus = new HiddenStat();

            Mob m = go.AddComponent<Mob>();
            m.Kind = kind;
            m._home = home;
            go.SetActive(true);
            return m;
        }

        private void Awake()
        {
            _st = GetComponent<StatusC>();
            _cc = GetComponent<CharacterController>();
            _hp = _st.health;
            _wait = Random.Range(0.5f, 3f);
            _to = transform.position;
            _loot = Crops.Named(Kind.Carry[Random.Range(0, Kind.Carry.Length)]);
            Dress();
        }

        private void OnEnable() => All.Add(this);
        private void OnDisable() => All.Remove(this);

        // ── 모습 ─────────────────────────────────────────────
        /// <summary>슬라임의 몸, 그리고 터질 때 흩어지는 방울의 재질.</summary>
        private Material Skin()
        {
            Material m;
            if (!Skins.TryGetValue(Kind.Color, out m) || m == null) Skins[Kind.Color] = m = Kind.Attack == Move.Butt || Kind.Attack == Move.Roll ? Art.Plain(Kind.Color) : Art.Jelly(Kind.Color);
            return m;
        }

        private void Dress()
        {
            _body = new GameObject("몸").transform;
            _body.SetParent(transform, false);
            float top;
            switch (Kind.Attack)
            {
                case Move.Butt:
                    Art.Make("mush_body", Art.Solid, _body);
                    Art.Make("mush_cap", Art.Solid, _body);
                    _footL = Art.Make("mush_foot", Art.Solid, transform).transform;
                    _footR = Art.Make("mush_foot", Art.Solid, transform).transform;
                    _footL.localScale = _footR.localScale = Vector3.one * Kind.Size;
                    top = 0.85f;
                    break;
                case Move.Roll:
                    _ball = Art.Make("burr", Art.Solid, _body, new Vector3(0f, 0.36f, 0f)).transform;
                    top = 0.76f;
                    break;
                default:
                    string shape = Kind.Attack == Move.Spit ? "slime_drop" : "slime";
                    Art.Make(shape, Skin(), _body);
                    Art.Make(shape + "_face", Art.Solid, _body);
                    if (Kind == Monsters.Green) Art.Make("slime_leaf", Art.Leaf, _body);
                    if (Kind == Monsters.King) Art.Make("crown", Art.Solid, _body, new Vector3(0f, 0.6f, 0f)).transform.localRotation = Quaternion.Euler(0f, 0f, -8f);
                    top = Kind.Attack == Move.Spit ? 0.9f : 0.75f;
                    break;
            }
            _body.localScale = Vector3.one * Kind.Size;
            _parts = GetComponentsInChildren<Renderer>();
            _skins = new Material[_parts.Length];
            for (int i = 0; i < _parts.Length; i++) _skins[i] = _parts[i].sharedMaterial;
            _bang = Art.Make("bang", Art.Solid, transform, Vector3.up * (top * Kind.Size + 0.15f)).transform;
            _bang.gameObject.SetActive(false);
            if (_white == null) _white = Art.Plain(Color.white);
            if (_gold == null) _gold = Art.Plain(new Color(1f, 0.82f, 0.25f));
            _stars = new GameObject("별").transform;
            _stars.SetParent(transform, false);
            _stars.localPosition = Vector3.up * (top * Kind.Size + 0.12f);
            for (int i = 0; i < 3; i++)
                Art.Make("drop", _gold, _stars, Quaternion.Euler(0f, i * 120f, 0f) * Vector3.forward * (0.24f + 0.1f * Kind.Size)).transform.localScale = Vector3.one * 0.085f;
            _stars.gameObject.SetActive(false);
        }

        // ── 생각 ─────────────────────────────────────────────
        private void Go(State s)
        {
            _state = s;
            _time = 0f;
            _struck = false;
            _bang.gameObject.SetActive(s == State.Notice);
            _stars.gameObject.SetActive(s == State.Dizzy);
        }

        private void Update()
        {
            float dt = Time.deltaTime;
            if (dt <= 0f) return;
            bool held = World.ScreenBusy;
            if (!held || _state == State.Dead) _time += dt;
            _age += dt;
            if (_state == State.Dead) { Vanish(); return; }
            if (_st.dead) { Die(); return; }
            if (_st.health < _hp) Hurt();
            _hp = _st.health;
            _go = Vector3.zero;
            _hopRest = 1.2f;
            if (!held) Think();
            Walk(dt, held);
            Pose(dt);
        }

        private void Think()
        {
            Transform p = Monsters.Target;
            Vector3 me = transform.position, to = p != null ? p.position - me : Vector3.zero;
            float high = Mathf.Abs(to.y), d;
            to.y = 0f;
            d = to.magnitude;
            // 가스에 취하거나 게임이 멈춰 세운 동안에는 어질어질
            if (_smell == null && Time.time >= _next) { _next = Time.time + 0.5f; _smell = GetComponent<StenchMeterC>(); }
            bool stunned = (_smell != null && _smell.Stage != StenchStage.无) || (_st.freeze && !_st.isInHitStun);
            if (stunned && _state != State.Dizzy) { _wait = 0.4f; Go(State.Dizzy); }
            float home = Flat(me - _home).magnitude;
            if (Angry && _state != State.Dizzy && _state != State.Strike && (p == null || home > 20f || d > 18f || Monsters.Home(me))) Go(State.Leave);

            switch (_state)
            {
                case State.Idle:
                    if (p != null && d < Kind.See && high < 3f) { Notice(); break; }
                    if (_time < _wait) break;
                    if (Flat(me - _to).magnitude < 0.5f || _time > _wait + 6f || _blocked)
                    {
                        Vector2 r = Random.insideUnitCircle * 6f;
                        _to = _home + new Vector3(r.x, 0f, r.y);
                        _wait = Random.Range(1f, 4f);
                        _time = 0f;
                        break;
                    }
                    Toward(_to - me, 0.55f);
                    break;
                case State.Notice:
                    Face(to, 500f);
                    if (_time > 0.7f) Go(State.Chase);
                    break;
                case State.Chase:
                    _hopRest = 0.28f;
                    Chase(to, d);
                    break;
                case State.Windup:
                    if (_time < _wait * 0.65f) Face(to, 500f); // 덤벼들 방향은 미리 정해지므로 옆으로 피할 수 있다
                    if (_time < _wait) break;
                    _aim = transform.forward * Mathf.Max(1f, d);
                    Launch();
                    break;
                case State.Strike:
                    Strike();
                    break;
                case State.Rest:
                    if (_time > _wait) Go(State.Chase);
                    break;
                case State.Dizzy:
                    if (_time > _wait && !stunned) Go(State.Chase);
                    break;
                case State.Leave:
                    _hopRest = 0.15f;
                    if (home < 2.5f || _time > 25f)
                    {
                        _st.health = _hp = _st.totalMaxHealth;
                        _to = me;
                        Go(State.Idle);
                    }
                    else Toward(_home - me, 1.5f);
                    break;
            }
        }

        private void Notice()
        {
            if (Monsters.Target == null) return;
            Go(State.Notice);
            _squashSpeed = 5f;
            Sound.Play("앗", transform.position, 0.6f);
            Monsters.Notice(Kind);
        }

        private void Chase(Vector3 to, float d)
        {
            bool ready = Time.time >= _ready && _air < 0f && !_st.isInHitStun;
            switch (Kind.Attack)
            {
                case Move.Spit: // 거리를 두고 물방울을 뱉는다
                    if (d < 3f) Toward(-to, 1.1f);
                    else if (d > 6.5f) Toward(to, 1f);
                    else Face(to, 400f);
                    if (ready && d < 8f) Ready(0.45f);
                    break;
                case Move.Stomp:
                    Toward(to, 1f);
                    if (ready && d < 5.5f) Ready(0.6f);
                    break;
                case Move.Roll:
                    Toward(to, 1f);
                    if (ready && d < 7f) Ready(0.6f);
                    break;
                default:
                    Toward(to, 1f);
                    if (ready && d < 2.6f + _cc.radius) Ready(Kind.Attack == Move.Butt ? 0.5f : 0.38f);
                    break;
            }
        }

        private void Ready(float seconds)
        {
            _wait = seconds;
            Go(State.Windup);
        }

        /// <summary>노린 곳으로 뛰거나 돌진하거나 뱉는다.</summary>
        private void Launch()
        {
            float d = _aim.magnitude;
            switch (Kind.Attack)
            {
                case Move.Spit:
                    Sound.Play("찍", transform.position, 0.7f);
                    _squashSpeed = 7f;
                    Spit.Shoot(this, Skin(), transform.position + Vector3.up * 0.3f * Kind.Size + transform.forward * 0.5f * Kind.Size);
                    _ready = Time.time + Random.Range(2f, 2.8f);
                    Recover(0.5f);
                    return;
                case Move.Stomp:
                    Hop(0.85f, 1.9f);
                    _go = _aim.normalized * Mathf.Min(d, 5.5f) / 0.85f;
                    break;
                case Move.Bump:
                    Hop(0.38f, 0.45f);
                    _go = _aim.normalized * Mathf.Min(d + 0.2f, 3.2f) / 0.38f;
                    break;
                default:
                    _go = _aim.normalized * 6.5f;
                    break;
            }
            _aim = _go;
            Go(State.Strike);
        }

        private void Strike()
        {
            _go = _aim;
            if (Kind.Attack == Move.Stomp)
            {
                if (_air >= 0f) return;
                // 쿵! 둘레에 있으면 맞는다
                Sound.Play("철퍽", transform.position, 1f);
                Bits.Burst(transform.position + Vector3.up * 0.1f, Skin(), 14, 0.16f, 4.5f);
                _squashSpeed = -9f;
                Transform p = Monsters.Target;
                if (p != null && Flat(p.position - transform.position).magnitude < 1.8f && Mathf.Abs(p.position.y - transform.position.y) < 1f) Monsters.Hit(Kind, gameObject);
                _ready = Time.time + 1.5f;
                if (_state == State.Strike) Recover(1.4f); // 튕겨 냈으면 이미 어질어질하다
                return;
            }
            Transform t = Monsters.Target;
            Vector3 to = t != null ? t.position - transform.position : Vector3.zero;
            if (t != null && !_struck && Mathf.Abs(to.y) < 1f && Flat(to).magnitude < _cc.radius + 0.34f)
            {
                _struck = true;
                Bounce(-Flat(to).normalized * 3.5f);
                Monsters.Hit(Kind, gameObject);
                if (_state == State.Strike) Recover(Kind.Attack == Move.Roll ? 0.6f : 0.9f);
                return;
            }
            float limit = Kind.Attack == Move.Bump ? 0.4f : Kind.Attack == Move.Butt ? 0.45f : 1.25f;
            if (_time < limit && !(_blocked && _time > 0.1f)) return;
            if (Kind.Attack == Move.Roll) { _wait = 1.4f; Go(State.Dizzy); _ready = Time.time + 2f; } // 굴러가다 지치면 빈틈이 생긴다
            else Recover(0.9f);
        }

        private void Recover(float seconds)
        {
            _wait = seconds;
            _ready = Mathf.Max(_ready, Time.time + seconds + 0.3f);
            Go(State.Rest);
        }

        /// <summary>플레이어가 튕겨 내기에 성공하면 게임이 불러 준다.</summary>
        private void OnParried(GameObject by)
        {
            if (_state == State.Dead) return;
            Bounce(Flat(transform.position - by.transform.position).normalized * 5f);
            _wait = 2f;
            Go(State.Dizzy);
        }

        private void Hurt()
        {
            _flash = 0.09f;
            _squashSpeed = -8f;
            Sound.Play("톡", transform.position, 0.6f);
            Monsters.Fight();
            if (_state == State.Idle || (_state == State.Leave && Flat(transform.position - _home).magnitude < 15f)) Notice();
        }

        private void Die()
        {
            Go(State.Dead);
            _cc.enabled = false;
            Vector3 at = transform.position + Vector3.up * 0.3f * Kind.Size;
            Sound.Play("퐁", at);
            Bits.Burst(at, Skin(), Kind.Size > 2f ? 26 : 12, 0.12f * Mathf.Sqrt(Kind.Size), 3.5f);
            Crops.Drop(_loot != null ? _loot.Item : Crops.Potato, Kind == Monsters.King ? 3 : 1, transform.position + Vector3.up * 0.4f);
            if (Kind == Monsters.King)
            {
                for (int i = 0; i < 3; i++) // 꼬마 슬라임으로 갈라진다
                {
                    Vector3 way = Quaternion.Euler(0f, i * 120f, 0f) * transform.forward;
                    Mob m = Make(Monsters.Tiny, World.Ground(transform.position.x + way.x * 1.2f, transform.position.z + way.z * 1.2f), _home);
                    m.Bounce(way * 4f);
                    m.Go(State.Chase);
                    m._ready = Time.time + 1.2f;
                }
            }
            if (PlayerRuntimeHub.Status != null) PlayerRuntimeHub.Status.gainEXP(Kind.Exp);
            Monsters.Beat(this);
        }

        /// <summary>납작해졌다가 부풀며 터져 사라진다. 오브젝트는 게임의 StatusC가 치운다.</summary>
        private void Vanish()
        {
            float t = _time / 0.28f, s = t < 0.35f ? 1f + t * 0.9f : Mathf.Max(0f, 1.32f * (1f - (t - 0.35f) / 0.65f));
            _body.localScale = Vector3.one * Kind.Size * s;
            if (_footL != null) _footL.localScale = _footR.localScale = _body.localScale;
        }

        // ── 움직임 ───────────────────────────────────────────
        private static Vector3 Flat(Vector3 v) => new Vector3(v.x, 0f, v.z);

        private void Face(Vector3 dir, float speed)
        {
            dir.y = 0f;
            if (dir.sqrMagnitude > 0.01f) transform.rotation = Quaternion.RotateTowards(transform.rotation, Quaternion.LookRotation(dir), speed * Time.deltaTime);
        }

        private void Toward(Vector3 dir, float pace)
        {
            dir.y = 0f;
            if (dir.sqrMagnitude < 0.01f) return;
            dir.Normalize();
            if (_air < 0f || _ball != null || _footL != null) Face(dir, 360f);
            _go = dir * Kind.Speed * pace;
        }

        private void Hop(float seconds, float height)
        {
            _air = 0f;
            _airTime = seconds;
            _jump = height;
            _squashSpeed = 6f;
            if (Close(16f)) Sound.Play("통통", transform.position, 0.35f);
        }

        private void Bounce(Vector3 speed) => _knock = speed;

        private bool Close(float d) => PlayerRuntimeHub.Player != null && (PlayerRuntimeHub.Player.transform.position - transform.position).sqrMagnitude < d * d;

        private void Walk(float dt, bool held)
        {
            bool hopper = _ball == null && _footL == null;
            Vector3 v = _go;
            if (_st.isInHitStun || held) v = Vector3.zero;
            if (hopper && _state != State.Strike)
            {
                // 슬라임은 뛰어오른 동안에만 나아간다
                if (_air < 0f)
                {
                    _step += dt;
                    if (v.sqrMagnitude > 0.01f && _step > _hopRest * (Kind.Size > 2f ? 1.5f : 1f)) { _step = 0f; Hop(Kind.Size > 2f ? 0.55f : 0.4f, 0.28f + 0.16f * Kind.Size); }
                    else v = Vector3.zero;
                }
                else v *= 1.6f;
            }
            if (_air >= 0f)
            {
                _air += dt / _airTime;
                if (_air >= 1f)
                {
                    _air = -1f;
                    _squashSpeed = -6f;
                    if (_state != State.Strike && Close(16f)) Sound.Play("철퍽", transform.position, 0.3f);
                }
            }
            // 절벽이나 바위 쪽으로는 가지 않는다
            bool moving = v.sqrMagnitude > 0.01f;
            _path -= dt;
            if (!moving) _blocked = false;
            else if (_path <= 0f)
            {
                _path = 0.2f;
                Vector3 me = transform.position, ahead = me + v.normalized * (_cc.radius + 0.6f);
                _blocked = Mathf.Abs(World.Ground(ahead.x, ahead.z).y - me.y) > 1.1f;
                float floor = World.Ground(me.x, me.z).y;
                if (me.y < floor - 1.5f) // 땅 밑으로 빠졌으면 꺼내 준다
                {
                    _cc.enabled = false;
                    transform.position = new Vector3(me.x, floor + 0.1f, me.z);
                    _cc.enabled = true;
                }
            }
            if (_blocked) v = Vector3.zero;
            _knock = Vector3.MoveTowards(_knock, Vector3.zero, dt * 14f);
            _fall = _cc.isGrounded ? -2f : _fall - 14f * dt;
            Vector3 was = transform.position;
            CollisionFlags hit = _cc.Move((v + _knock + Aside() + Vector3.up * _fall) * dt);
            if ((hit & CollisionFlags.Sides) != 0 && v.sqrMagnitude > 0.01f && Flat(transform.position - was).magnitude < v.magnitude * dt * 0.3f && _state != State.Chase) _blocked = true;

            float moved = Flat(transform.position - was).magnitude;
            if (_ball != null)
            {
                if (moved > 0.0005f && !_st.isInHitStun)
                {
                    _ball.Rotate(Vector3.Cross(Vector3.up, Flat(transform.position - was)).normalized, moved / (0.33f * Kind.Size) * Mathf.Rad2Deg, Space.World);
                    _step += moved;
                    if (_step > 0.9f && Close(16f)) { _step = 0f; Sound.Play("데굴", transform.position, 0.4f); }
                }
                else _ball.localRotation = Quaternion.RotateTowards(_ball.localRotation, Quaternion.identity, 420f * dt); // 멈추면 얼굴이 앞으로 온다
            }
            else if (_footL != null) _step += moved * 9f / Kind.Size;
        }

        /// <summary>다른 몬스터와 겹친 만큼 옆으로 비켜난다. 덩치가 클수록 덜 밀리고, 덤벼드는 동안에는 노린 길을 벗어나지 않는다.</summary>
        private Vector3 Aside()
        {
            Vector3 push = Vector3.zero;
            if (_state == State.Strike) return push;
            foreach (Mob m in All)
            {
                if (m == this || !m._cc.enabled) continue;
                Vector3 way = Flat(transform.position - m.transform.position);
                float over = _cc.radius + m._cc.radius + 0.1f - way.magnitude;
                if (over <= 0f) continue;
                if (way.sqrMagnitude < 0.0001f) way = Quaternion.Euler(0f, All.IndexOf(this) * 97f, 0f) * Vector3.forward; // 똑같은 자리에 있으면 아무 쪽으로나
                push += way.normalized * over * m.Kind.Size / (Kind.Size + m.Kind.Size);
            }
            return Vector3.ClampMagnitude(push * 20f, 5f);
        }

        private void Pose(float dt)
        {
            // 용수철처럼 찌그러졌다 돌아온다
            float want = _state == State.Windup ? -0.28f * Mathf.Clamp01(_time / 0.2f) : _state == State.Dizzy ? -0.08f : 0.03f * Mathf.Sin(Time.time * 3f + _home.x);
            for (float left = dt; left > 0f; left -= 0.01f)
            {
                float h = Mathf.Min(left, 0.01f);
                _squashSpeed += ((want - _squash) * 240f - _squashSpeed * 13f) * h;
                _squash += _squashSpeed * h;
            }
            _squash = Mathf.Clamp(_squash, -0.5f, 0.5f);
            float soft = _ball != null ? 0.35f : _footL != null ? 0.5f : 1f, y = 1f + _squash * soft, x = 1f / Mathf.Sqrt(y);
            float lift = _air >= 0f ? 4f * _jump * _air * (1f - _air) : 0f;
            _body.localScale = new Vector3(x, y, x) * (Kind.Size * Mathf.Clamp01(_age * 2.5f)); // 나타날 때는 작게 돋아난다

            float roll = 0f, lean = 0f;
            if (_footL != null)
            {
                // 버섯돌이: 뒤뚱뒤뚱 걷고, 박치기 전에 몸을 뒤로 젖힌다
                float s = Mathf.Sin(_step), c = Mathf.Cos(_step), go = _go.sqrMagnitude > 0.01f && !_st.isInHitStun ? 1f : 0f;
                Foot(_footL, -0.1f, s * go, c * go);
                Foot(_footR, 0.1f, -s * go, -c * go);
                roll = s * 7f * go;
                lean = _state == State.Windup ? -28f : _state == State.Strike ? 48f : 0f;
            }
            else if (_ball != null && _state == State.Windup) roll = Mathf.Sin(_time * 55f) * 9f; // 밤송이: 부르르 떨면 곧 굴러온다
            if (_state == State.Dizzy) { roll += Mathf.Sin(_time * 5f) * 9f; _stars.localRotation = Quaternion.Euler(0f, _time * 260f, 0f); }
            _tilt = Mathf.MoveTowards(_tilt, lean, 260f * dt);
            _body.localPosition = Vector3.up * lift;
            _body.localRotation = Quaternion.Euler(_tilt, 0f, roll);
            if (_state == State.Notice) _bang.localScale = Vector3.one * (0.7f + 0.3f * Kind.Size) * Mathf.Min(1f, _time * 9f) * (1f + 0.25f * Mathf.Exp(-_time * 8f) * Mathf.Sin(_time * 30f));

            // 맞으면 잠깐 하얗게 번쩍인다
            bool flash = _flash > 0f;
            _flash -= dt;
            if (flash)
                for (int i = 0; i < _parts.Length; i++) _parts[i].sharedMaterial = _flash > 0f ? _white : _skins[i];
        }

        private void Foot(Transform f, float x, float s, float c)
        {
            f.localPosition = new Vector3(x, Mathf.Max(0f, c) * 0.06f, 0.04f + s * 0.09f) * Kind.Size;
        }
    }

    /// <summary>파란 슬라임이 뱉는 물방울.</summary>
    internal sealed class Spit : MonoBehaviour
    {
        private const float Pull = 5f;
        private Mob _from;
        private Kind _kind;
        private Material _skin;
        private Vector3 _speed;
        private float _until;

        public static void Shoot(Mob from, Material skin, Vector3 at)
        {
            Transform p = Monsters.Target;
            if (p == null) return;
            GameObject go = Art.Make("drop", skin, null, at);
            go.name = "물방울";
            go.transform.localScale = Vector3.one * 0.3f;
            Spit s = go.AddComponent<Spit>();
            s._from = from;
            s._kind = from.Kind;
            s._skin = skin;
            Vector3 to = p.position + Vector3.up * 0.55f - at;
            float t = Mathf.Max(0.25f, to.magnitude / 7f);
            s._speed = to / t + Vector3.up * Pull * t / 2f; // 살짝 포물선을 그려 지금 선 자리에 떨어진다
            s._until = Time.time + 2.5f;
        }

        private void Update()
        {
            if (World.ScreenBusy) return;
            float dt = Time.deltaTime;
            Vector3 was = transform.position, now = was + _speed * dt;
            _speed += Vector3.down * Pull * dt;
            transform.position = now;
            if (_speed.sqrMagnitude > 0.01f) transform.rotation = Quaternion.LookRotation(_speed) * Quaternion.Euler(90f, 0f, 0f);
            Transform p = Monsters.Target;
            if (p != null)
            {
                Vector3 chest = p.position + Vector3.up * Mathf.Clamp(now.y - p.position.y, 0.2f, 1.1f);
                if ((chest - now).sqrMagnitude < 0.42f * 0.42f)
                {
                    Monsters.Hit(_kind, _from != null ? _from.gameObject : null);
                    Splash();
                    return;
                }
            }
            // 땅, 벽, 나무에 부딪히면 튄다 (플레이어와 몬스터는 위에서 따로 본다)
            if (Time.time > _until || Physics.Linecast(was, now, ~((1 << 3) | (1 << 7) | (1 << 10)), QueryTriggerInteraction.Ignore)) Splash();
        }

        private void Splash()
        {
            Sound.Play("철퍽", transform.position, 0.45f);
            Bits.Burst(transform.position, _skin, 7, 0.09f, 2.4f);
            Destroy(gameObject);
        }
    }

    /// <summary>터지거나 튈 때 흩어지는 작은 방울들.</summary>
    internal sealed class Bits : MonoBehaviour
    {
        private Vector3[] _speed;
        private float _size, _time, _floor;

        public static void Burst(Vector3 at, Material skin, int count, float size, float speed)
        {
            GameObject go = new GameObject("방울들");
            go.transform.position = at;
            Bits b = go.AddComponent<Bits>();
            b._size = size;
            b._floor = World.Ground(at.x, at.z).y + size * 0.3f;
            b._speed = new Vector3[count];
            for (int i = 0; i < count; i++)
            {
                Vector3 v = Quaternion.Euler(0f, i * 360f / count + Random.Range(-15f, 15f), 0f) * Vector3.forward;
                b._speed[i] = (v + Vector3.up * Random.Range(0.4f, 1.5f)) * speed * Random.Range(0.6f, 1f);
                Art.Make("drop", skin, go.transform);
            }
            b.Update();
        }

        private void Update()
        {
            float dt = Time.deltaTime;
            _time += dt;
            if (_time > 0.75f) { Destroy(gameObject); return; }
            for (int i = 0; i < _speed.Length; i++)
            {
                Transform t = transform.GetChild(i);
                _speed[i] += Vector3.down * 12f * dt;
                Vector3 p = t.position + _speed[i] * dt;
                if (p.y < _floor) { p.y = _floor; _speed[i] = new Vector3(_speed[i].x * 0.4f, 0f, _speed[i].z * 0.4f); }
                t.position = p;
                t.localScale = Vector3.one * _size * (1f - _time / 0.75f) * (0.7f + 0.6f * ((i * 7) % 5) / 4f);
            }
        }
    }
}
