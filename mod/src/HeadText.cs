using UnityEngine;

namespace YuhanMod
{
    /// <summary>캐릭터 머리 위에 잠깐 띄우는 글.</summary>
    internal sealed class HeadText : MonoBehaviour
    {
        private static HeadText _me;

        private string _text = "";
        private float _until;
        private GUIStyle _style;

        /// <summary>떠 있는 글이 화면에서 차지하는 자리. 없으면 넓이가 0이다. 말풍선이 여기를 비켜 뜬다.</summary>
        public static Rect Place { get; private set; }

        public static void Show(string text, float seconds = 1.8f)
        {
            if (_me == null)
            {
                GameObject go = new GameObject("YuhanMod.HeadText");
                DontDestroyOnLoad(go);
                _me = go.AddComponent<HeadText>();
            }
            _me._text = text.Replace("…", "..."); // 글꼴에 말줄임표가 없다
            _me._until = Time.time + seconds;
            _me.enabled = true; // 띄울 글이 없는 동안에는 OnGUI가 불리지 않게 꺼 둔다
        }

        private void OnDisable() => Place = default;

        private void OnGUI()
        {
            if (Time.time >= _until) { enabled = false; return; }
            PlayerGutSystem player = PlayerGutSystem.Player;
            Camera cam = Camera.main;
            if (Event.current.type != EventType.Repaint) return;
            Place = default;
            if (player == null || cam == null || PlayerInputGate.Hard) return;
            Vector3 p = cam.WorldToScreenPoint(player.transform.position + Vector3.up * 1.42f);
            if (p.z <= 0f) return;
            if (_style == null) _style = new GUIStyle { font = new Font(Korean.FontPath), alignment = TextAnchor.LowerCenter, richText = false };
            float u = Screen.height / 1080f;
            _style.fontSize = Mathf.Max(10, Mathf.RoundToInt(36f * u));
            Rect r = new Rect(p.x - 300f * u, Mathf.Max(0f, Screen.height - p.y - 60f * u), 600f * u, 60f * u);
            _style.normal.textColor = new Color(0f, 0f, 0f, 0.8f);
            GUI.Label(new Rect(r.x + 2f, r.y + 2f, r.width, r.height), _text, _style);
            _style.normal.textColor = new Color(1f, 0.85f, 0.5f);
            GUI.Label(r, _text, _style);
            Vector2 size = _style.CalcSize(new GUIContent(_text));
            Place = new Rect(p.x - size.x * 0.5f, r.yMax - size.y, size.x, size.y);
        }
    }
}
