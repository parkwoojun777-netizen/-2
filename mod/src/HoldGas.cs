using System;
using System.Collections.Generic;
using System.Globalization;
using System.IO;
using Cooking;
using Growth;
using HarmonyLib;
using MangaEmote;
using UnityEngine;

namespace YuhanMod
{
    /// <summary>
    /// 가스 참기. 키를 누르는 동안 인내심을 써서 새는 것을 막고 압축을 쌓는다.
    /// 압축은 다음 방귀 공격을 강화하고, 인내심이 바닥나면 강제로 샌다.
    /// </summary>
    public sealed class HoldGas : MonoBehaviour
    {
        private const string PowerId = "가스 참기·압축";
        private const string SlowId = "가스 참기·감속";

        // 설정 (Mods/YuhanMod/HoldGas.ini)
        private KeyCode _key = KeyCode.H;
        private KeyCode _key2 = KeyCode.Mouse3;
        private float _drain = 5f, _recover = 12f, _recoverDelay = 1.5f, _startMin = 15f;
        private float _resistCost = 25f, _maxPower = 60f, _powerRate = 8f, _keep = 6f;
        private float _slow = 25f, _exhaust = 5f;
        private bool _hud = true, _pose = true;

        public static HoldGas Instance { get; private set; }

        /// <summary>null 이 아니면 키보드 대신 이 값을 쓴다(자동 테스트용).</summary>
        public static bool? KeyOverride;

        public float Stamina { get; private set; } = 100f;
        public float Power { get; private set; }
        public bool Holding { get; private set; }
        public bool Exhausted => Time.time < _exhaustedUntil;

        /// <summary>새려는 순간을 막거나 한계가 올 때마다 1씩 는다. HoldPose 가 움찔하는 때를 안다.</summary>
        public int JoltCount { get; private set; }

        private PlayerGutSystem _gut;
        private PlayerGasResource _gas;
        private PlayerDefecation _poop;
        private float _lastGas, _recoverAt, _exhaustedUntil, _powerEnd, _spendAt, _resistUntil, _nextEmote, _toastUntil, _nextSweep;
        private float _appliedPower = -1f;
        private bool _slowed, _forcing;
        private string _toast = "";
        private Font _uiFont;
        private GUIStyle _style;

        public static void Install(Harmony h)
        {
            h.Patch(AccessTools.Method(typeof(PlayerGutSystem), "TriggerLowerLeak"),
                prefix: new HarmonyMethod(typeof(HoldGas), nameof(LeakPrefix)));
            GameObject go = new GameObject("YuhanMod.HoldGas");
            DontDestroyOnLoad(go);
            Instance = go.AddComponent<HoldGas>();
            if (Instance._pose) HoldPose.Install(h, go);
        }

        private void Awake()
        {
            Dictionary<string, string> c = new Dictionary<string, string>(StringComparer.OrdinalIgnoreCase);
            foreach (string line in File.ReadAllLines(Files.Extract("HoldGas.ini")))
            {
                int eq = line.IndexOf('=');
                if (eq > 0 && line[0] != '#') c[line.Substring(0, eq).Trim()] = line.Substring(eq + 1).Trim();
            }
            ReadKey(c, "Key", ref _key);
            ReadKey(c, "Key2", ref _key2);
            Read(c, "DrainPerSecond", ref _drain);
            Read(c, "RecoverPerSecond", ref _recover);
            Read(c, "RecoverDelay", ref _recoverDelay);
            Read(c, "MinStaminaToStart", ref _startMin);
            Read(c, "ResistLeakCost", ref _resistCost);
            Read(c, "MaxPowerPercent", ref _maxPower);
            Read(c, "PowerPerSecond", ref _powerRate);
            Read(c, "PowerKeepSeconds", ref _keep);
            Read(c, "SlowPercent", ref _slow);
            Read(c, "ExhaustSeconds", ref _exhaust);
            string hud;
            if (c.TryGetValue("ShowHud", out hud)) _hud = hud != "0";
            if (c.TryGetValue("ShowPose", out hud)) _pose = hud != "0";
        }

        private static void Read(Dictionary<string, string> c, string k, ref float v)
        {
            string s; float f;
            if (c.TryGetValue(k, out s) && float.TryParse(s, NumberStyles.Float, CultureInfo.InvariantCulture, out f) && f >= 0f) v = f;
        }

        private static void ReadKey(Dictionary<string, string> c, string k, ref KeyCode v)
        {
            string s; KeyCode key;
            if (c.TryGetValue(k, out s) && Enum.TryParse(s, true, out key)) v = key;
        }

        // ── 새는 순간 가로채기 ─────────────────────────────────
        private static bool LeakPrefix(PlayerGutSystem __instance, ref bool __result)
        {
            HoldGas me = Instance;
            if (me == null || !me.Holding || me._forcing || __instance != me._gut) return true;
            // 원본은 막힌 뒤 매 프레임 다시 시도할 수 있으므로, 한 번 참으면 잠깐은 추가 소모 없이 막는다.
            if (Time.time >= me._resistUntil)
            {
                if (me.Stamina < me._resistCost)
                {
                    me.Break();
                    __result = true;
                    return false;
                }
                me.Stamina -= me._resistCost;
                me._resistUntil = Time.time + 3f;
                me.JoltCount++;
                me.Toast("꾹 참았다!");
                me.Emote(EmoteKind.Shiver);
            }
            __result = false;
            return false;
        }

        private void Bind(PlayerGutSystem gut)
        {
            if (gut == _gut) return;
            if (_gas != null) _gas.GasChanged -= OnGasChanged;
            _gut = gut;
            _gas = gut != null ? gut.gas : null;
            _poop = gut != null ? gut.GetComponent<PlayerDefecation>() : null;
            Holding = false;
            _slowed = false;
            Power = 0f;
            _appliedPower = -1f;
            _spendAt = 0f;
            Stamina = 100f;
            _exhaustedUntil = 0f;
            if (_gas != null)
            {
                _lastGas = _gas.Current;
                _gas.GasChanged += OnGasChanged;
            }
        }

        private void OnGasChanged(float current, float max)
        {
            // 방귀 기술로 가스가 줄면, 피해 계산이 끝날 시간을 주고 압축을 소모한다.
            if (current < _lastGas - 0.01f && Power > 0f && _spendAt <= 0f && !_gut.IsLowerLeaking) _spendAt = Time.time + 0.6f;
            _lastGas = current;
        }

        private bool Dead => _gut.status != null && _gut.status.dead;

        private bool CanHold()
        {
            return !Dead && !_gut.IsLowerLeaking && !Exhausted && _gas.Current > 0f
                && !(_poop != null && _poop.IsDefecating) && Time.timeScale > 0f;
        }

        private void Update()
        {
            Bind(PlayerGutSystem.Player);
            if (_gut == null || _gas == null) return;

            bool pressed = KeyOverride ?? ((Input.GetKey(_key) || Input.GetKey(_key2)) && PlayerInputGate.KeyboardFree);
            bool want = pressed && CanHold() && (Holding || Stamina >= _startMin);
            if (want && !Holding) { Holding = true; _resistUntil = 0f; }
            else if (!want && Holding) Release();

            float dt = Time.deltaTime;
            if (Holding)
            {
                float gas = _gas.Normalized, urge = _gut.UrgeNormalized;
                Stamina -= _drain * (1f + gas + urge) * dt;
                Power = Mathf.Min(_maxPower, Power + _powerRate * (0.3f + 0.7f * gas) * dt);
                _powerEnd = Time.time + _keep;
                _recoverAt = Time.time + _recoverDelay;
                if (Stamina < 30f && Time.time >= _nextEmote) { _nextEmote = Time.time + 2.5f; Emote(EmoteKind.Sweat); }
                if (Stamina <= 0f) Break();
            }
            else if (Time.time >= _recoverAt && !Exhausted)
            {
                Stamina = Mathf.Min(100f, Stamina + _recover * dt);
            }

            if (Power > 0f && (Dead || Time.time >= _powerEnd || (_spendAt > 0f && Time.time >= _spendAt)))
            {
                Power = 0f;
                _spendAt = 0f;
            }
            SyncEffects();
        }

        private void Release()
        {
            Holding = false;
            _recoverAt = Time.time + _recoverDelay;
        }

        /// <summary>인내심 바닥: 게임 원래의 "새기"를 그대로 일으키고 압축을 잃는다.</summary>
        private void Break()
        {
            Stamina = 0f;
            Power = 0f;
            _spendAt = 0f;
            Holding = false;
            _exhaustedUntil = Time.time + _exhaust;
            _recoverAt = _exhaustedUntil;
            JoltCount++;
            Toast("더는 못 참아!");
            Emote(EmoteKind.Panic);
            _forcing = true;
            try { _gut.TriggerLowerLeak("참기 한계", ignoreCooldown: true); }
            finally { _forcing = false; }
        }

        private void SyncEffects()
        {
            StatusEffectsC fx = StatusEffects.Ensure(_gut.gameObject);
            if (fx == null) return;
            float p = Mathf.Floor(Power);
            if (p != _appliedPower)
            {
                fx.RemoveSource(PowerId);
                if (p >= 1f) fx.Apply(StatusEffectKind.放屁伤害, BuffValueMode.百分比, p, 120f, PowerId);
                _appliedPower = p;
            }
            // 저장 파일에 남아 있던 이전 효과가 불러오기로 되살아나는 경우를 치운다.
            if (Time.time >= _nextSweep)
            {
                _nextSweep = Time.time + 0.5f;
                if (Power <= 0f) fx.RemoveSource(PowerId);
                if (!Holding) fx.RemoveSource(SlowId);
            }
            if (Holding != _slowed)
            {
                fx.RemoveSource(SlowId);
                if (Holding && _slow > 0f) fx.Apply(StatusEffectKind.移动速度, BuffValueMode.百分比, -_slow, 120f, SlowId);
                _slowed = Holding;
            }
        }

        private void Emote(EmoteKind kind)
        {
            MangaEmotePlayer player = MangaEmotePlayer.For(_gut.gameObject);
            if (player != null) player.Play(kind);
        }

        private void Toast(string s)
        {
            _toast = s;
            _toastUntil = Time.time + 1.6f;
        }

        // ── 화면 표시 ─────────────────────────────────────────
        private void OnGUI()
        {
            if (!_hud || Event.current.type != EventType.Repaint || _gut == null) return;
            bool toast = Time.time < _toastUntil;
            if (!Holding && !toast && Power <= 0f && Stamina >= 100f) return;
            if (PlayerInputGate.Hard) return;

            if (_style == null)
            {
                _uiFont = new Font(Korean.FontPath);
                _style = new GUIStyle { font = _uiFont, alignment = TextAnchor.MiddleCenter, richText = false };
            }
            // 캐릭터의 동작을 가리지 않게 오른쪽 아래 장 그림의 왼쪽에 둔다.
            // 펼친 스킬 칸보다 위이고 피해 숫자가 뜨는 자리보다 아래라 서로 겹치지 않는다
            float u = Screen.height / 1080f;
            float w = 190f * u, h = 16f * u;
            float x = Screen.width - 275f * u - w, y = Screen.height * 0.815f;

            Fill(new Rect(x - 3f * u, y - 3f * u, w + 6f * u, h + 6f * u), new Color(0.16f, 0.1f, 0.12f, 0.75f));
            Color bar = Exhausted ? new Color(0.5f, 0.5f, 0.5f) : Color.Lerp(new Color(0.95f, 0.35f, 0.35f), new Color(1f, 0.72f, 0.8f), Stamina / 60f);
            Fill(new Rect(x, y, w * Mathf.Clamp01(Stamina / 100f), h), bar);
            if (_maxPower > 0f)
                Fill(new Rect(x, y + h + 5f * u, w * Mathf.Clamp01(Power / _maxPower), 5f * u), new Color(1f, 0.83f, 0.3f));

            string text = Exhausted ? "지침…" : "참기 " + Mathf.CeilToInt(Stamina) + "%";
            if (Power >= 1f) text += "   압축 +" + Mathf.FloorToInt(Power) + "%";
            Label(new Rect(x - w, y - 34f * u, w * 3f, 28f * u), text, 22f * u, Color.white);
            if (toast) Label(new Rect(x - w, y - 72f * u, w * 3f, 36f * u), _toast, 30f * u, new Color(1f, 0.85f, 0.5f));
        }

        private static void Fill(Rect r, Color c)
        {
            Color old = GUI.color;
            GUI.color = c;
            GUI.DrawTexture(r, Texture2D.whiteTexture);
            GUI.color = old;
        }

        private void Label(Rect r, string s, float size, Color c)
        {
            _style.fontSize = Mathf.Max(8, Mathf.RoundToInt(size));
            _style.normal.textColor = new Color(0f, 0f, 0f, 0.8f);
            GUI.Label(new Rect(r.x + 2f, r.y + 2f, r.width, r.height), s, _style);
            _style.normal.textColor = c;
            GUI.Label(r, s, _style);
        }
    }
}
