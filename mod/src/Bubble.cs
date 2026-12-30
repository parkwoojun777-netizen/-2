using UnityEngine;

namespace YuhanMod
{
    /// <summary>머리 위의 말풍선. 톡 튀어나와서 한 글자씩 적히고, 읽을 만큼 있다가 사라진다. 주인공과 상대가 하나씩 쓴다.</summary>
    internal sealed class Bubble : MonoBehaviour
    {
        private static readonly Color Paper = new Color(1f, 0.99f, 0.95f, 0.97f), Line = new Color(0.38f, 0.28f, 0.23f, 1f);
        private static Bubble _me, _other;

        private Transform _who; // null이면 주인공
        private string _text = "";
        private float _from, _until, _size;
        private GUIStyle _box, _letters;
        private Texture2D _tail;

        /// <summary>지금 주인공의 말풍선이 떠 있는지.</summary>
        public static bool Showing => Up(_me);
        /// <summary>지금 상대의 말풍선이 떠 있는지.</summary>
        public static bool Answering => Up(_other);

        public static void Say(string text) => Pop(ref _me, text, null);
        public static void Answer(string text, Transform who) => Pop(ref _other, text, who);
        public static void Stop() => Close(_me);
        public static void Hush() => Close(_other);

        private static bool Up(Bubble b) => b != null && b.enabled && Time.time < b._until;

        private static void Close(Bubble b)
        {
            if (b != null) b.enabled = false;
        }

        private static void Pop(ref Bubble b, string text, Transform who)
        {
            if (b == null)
            {
                GameObject go = new GameObject("YuhanMod.Bubble");
                DontDestroyOnLoad(go);
                b = go.AddComponent<Bubble>();
            }
            b._who = who;
            b._text = text = text.Replace("…", "..."); // 글꼴에 말줄임표가 없다
            b._from = Time.time;
            b._until = Time.time + Mathf.Clamp(1.4f + text.Length * 0.11f, 2.2f, 5f);
            b.enabled = true; // 말하지 않는 동안에는 OnGUI가 불리지 않게 꺼 둔다
        }

        private void OnGUI()
        {
            if (Time.time >= _until || (this == _other && _who == null)) { enabled = false; return; }
            PlayerGutSystem player = PlayerGutSystem.Player;
            Camera cam = Camera.main;
            if (Event.current.type != EventType.Repaint || player == null || cam == null) return;
            Vector3 p = cam.WorldToScreenPoint(this == _me ? player.transform.position + Vector3.up * 1.33f : _who.position + Vector3.up * 1.75f);
            if (p.z <= 0f) return;

            float u = Screen.height / 1080f, age = Time.time - _from;
            if (_size != u) Build(u);
            GUIContent all = new GUIContent(_text);
            float w = Mathf.Min(_letters.CalcSize(all).x + 1f, 440f * u), h = _letters.CalcHeight(all, w);
            Vector2 tip = new Vector2(p.x, Screen.height - p.y);
            float bw = w + 44f * u, bh = h + 26f * u;
            Rect text = HeadText.Place; // 머리 위에 다른 글이 떠 있으면 그 위로 비킨다
            if (text.width > 0f && new Rect(tip.x - bw * 0.5f, tip.y - _tail.height - bh, bw, _tail.height + bh).Overlaps(text)) tip.y = text.yMin;
            tip.x = Mathf.Clamp(tip.x, bw * 0.5f + 8f, Screen.width - bw * 0.5f - 8f);
            tip.y = Mathf.Clamp(tip.y, bh + _tail.height + 8f, Screen.height - 8f);
            Rect box = new Rect(tip.x - bw * 0.5f, tip.y - _tail.height - bh + 4f * u, bw, bh);

            Matrix4x4 was = GUI.matrix;
            float pop = age < 0.2f ? Mathf.Sin(age / 0.2f * 2.2f) / Mathf.Sin(2.2f) : 1f; // 살짝 커졌다가 제 크기로
            float left = _until - Time.time;
            GUIUtility.ScaleAroundPivot(Vector2.one * Mathf.Max(0.01f, pop), tip);
            GUI.color = new Color(1f, 1f, 1f, Mathf.Clamp01(left / 0.2f));
            _box.Draw(box, false, false, false, false);
            GUI.DrawTexture(new Rect(tip.x - _tail.width * 0.4f, tip.y - _tail.height, _tail.width, _tail.height), _tail);
            GUI.Label(new Rect(box.x + 22f * u, box.y + 13f * u, w, h), _text.Substring(0, Mathf.Clamp((int)(age * 32f), 0, _text.Length)), _letters);
            GUI.color = Color.white;
            GUI.matrix = was;
        }

        /// <summary>화면 크기에 맞춰 둥근 상자와 꼬리 그림을 만든다.</summary>
        private void Build(float u)
        {
            _size = u;
            float edge = Mathf.Max(1.5f, 3f * u), round = 24f * u;
            int n = Mathf.CeilToInt(round) * 2 + 4;
            Texture2D box = Draw(n, n, (x, y) =>
            {
                float half = n * 0.5f, dx = Mathf.Max(Mathf.Abs(x - half) - (half - round), 0f), dy = Mathf.Max(Mathf.Abs(y - half) - (half - round), 0f);
                return round - Mathf.Sqrt(dx * dx + dy * dy);
            }, edge);
            // 꼬리는 아래로 뾰족한 세모. 위쪽은 상자의 테두리를 덮어 이어진 것처럼 보이게 한다
            int tw = Mathf.CeilToInt(30f * u), th = Mathf.CeilToInt(26f * u);
            _tail = Draw(tw, th, (x, y) =>
            {
                float t = y / th, l = Mathf.Lerp(tw * 0.4f, 0f, t), r = Mathf.Lerp(tw * 0.4f, tw, t);
                return Mathf.Min(x - l, r - x) * 0.85f;
            }, edge);
            int b = n / 2 - 1;
            _box = new GUIStyle { normal = { background = box }, border = new RectOffset(b, b, b, b) };
            _letters = new GUIStyle { font = new Font(Korean.FontPath), fontSize = Mathf.Max(11, Mathf.RoundToInt(31f * u)), wordWrap = true, richText = false, alignment = TextAnchor.UpperLeft };
            _letters.normal.textColor = new Color(0.27f, 0.19f, 0.15f);
        }

        /// <summary>inside는 그 점이 테두리 안쪽으로 몇 픽셀 들어와 있는지를 준다.</summary>
        private static Texture2D Draw(int w, int h, System.Func<float, float, float> inside, float edge)
        {
            Texture2D t = new Texture2D(w, h, TextureFormat.RGBA32, false) { wrapMode = TextureWrapMode.Clamp, hideFlags = HideFlags.HideAndDontSave };
            Color[] c = new Color[w * h];
            for (int y = 0; y < h; y++)
                for (int x = 0; x < w; x++)
                {
                    float d = inside(x + 0.5f, y + 0.5f);
                    Color a = Color.Lerp(Line, Paper, Mathf.Clamp01(d - edge + 0.5f));
                    a.a *= Mathf.Clamp01(d + 0.5f);
                    c[y * w + x] = a;
                }
            t.SetPixels(c);
            t.Apply();
            return t;
        }
    }
}
