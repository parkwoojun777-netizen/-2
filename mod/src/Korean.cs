using System;
using System.Collections.Generic;
using System.IO;
using System.Text.RegularExpressions;
using HarmonyLib;
using TMPro;
using UnityEngine;
using UnityEngine.SceneManagement;
using UnityEngine.UI;

namespace YuhanMod
{
    /// <summary>게임의 "영어" 자리를 한국어로 바꾼다. 언어를 중국어/일본어로 바꾸면 원문이 그대로 나온다.</summary>
    public static class Korean
    {
        // 예전 판은 중국어 이름 폴더에서 켜지지 못하고 "처음 실행" 표시만 남겼으므로, 새 이름으로 한 번 더 한국어를 고른다
        private const string FirstRunKey = "yuhanmod.korean.firstrun2";

        private static readonly Dictionary<string, string> Exact = new Dictionary<string, string>();
        private static readonly List<KeyValuePair<Regex, string>> Patterns = new List<KeyValuePair<Regex, string>>();
        private static readonly Dictionary<string, string> Cache = new Dictionary<string, string>();
        private static readonly HashSet<TMP_FontAsset> PatchedFonts = new HashSet<TMP_FontAsset>();
        private static TMP_FontAsset _font;
        private static TMP_FontAsset _osFont;
        private static bool _osTried;

        private static string _fontPath;

        public static string FontPath => _fontPath ?? (_fontPath = Files.Extract("Jua-Regular.ttf"));

        private static bool Active => LocalizationManager.Current == GameLanguage.English;

        public static void Install(Harmony h)
        {
            Load(Files.Text("ko_text.tsv"), (a, b) => Exact[a] = b);
            Load(Files.UserText("ko_text.tsv"), (a, b) => Exact[a] = b);
            Load(Files.Text("ko_pattern.tsv"), (a, b) =>
                Patterns.Add(new KeyValuePair<Regex, string>(new Regex(a, RegexOptions.CultureInvariant), b)));

            if (PlayerPrefs.GetInt(FirstRunKey, 0) == 0)
            {
                PlayerPrefs.SetInt(LocalizationManager.PrefsKey, (int)GameLanguage.English);
                PlayerPrefs.SetInt(FirstRunKey, 1);
                PlayerPrefs.Save();
            }

            h.Patch(AccessTools.Method(typeof(LocLangDatabase), "Reload"),
                prefix: new HarmonyMethod(typeof(Korean), nameof(ReloadPrefix)),
                postfix: new HarmonyMethod(typeof(Korean), nameof(ReloadPostfix)));
            h.Patch(AccessTools.Method(typeof(LocalizationManager), "Pick"),
                postfix: new HarmonyMethod(typeof(Korean), nameof(PickPostfix)));
            h.Patch(AccessTools.Method(typeof(LocalizedString), "Resolve"),
                postfix: new HarmonyMethod(typeof(Korean), nameof(ResolvePostfix)));
            h.Patch(AccessTools.Method(typeof(LocalizationManager), "GetLocOrFallback"),
                postfix: new HarmonyMethod(typeof(Korean), nameof(FallbackPostfix)));
            h.Patch(AccessTools.PropertySetter(typeof(TMP_Text), "text"),
                prefix: new HarmonyMethod(typeof(Korean), nameof(TextPrefix)));
            h.Patch(AccessTools.PropertySetter(typeof(Text), "text"),
                prefix: new HarmonyMethod(typeof(Korean), nameof(TextPrefix)));
            h.Patch(AccessTools.DeclaredMethod(typeof(TextMeshProUGUI), "OnEnable"),
                prefix: new HarmonyMethod(typeof(Korean), nameof(TmpEnable)));
            h.Patch(AccessTools.DeclaredMethod(typeof(Text), "OnEnable"),
                prefix: new HarmonyMethod(typeof(Korean), nameof(UiTextEnable)));
            h.Patch(AccessTools.Method(typeof(TMP_MaterialManager), "GetFallbackMaterial", new[] { typeof(Material), typeof(Material) }),
                prefix: new HarmonyMethod(typeof(Korean), nameof(FallbackMaterialPrefix)));

            SceneManager.sceneLoaded += (s, m) => PatchFonts();
            PatchFonts();
        }

        private static void Load(string tsv, Action<string, string> add)
        {
            foreach (string row in tsv.Split('\n'))
            {
                string line = row.TrimEnd('\r');
                if (line.Length == 0 || line[0] == '#') continue;
                int tab = line.IndexOf('\t');
                if (tab > 0) add(line.Substring(0, tab).Replace("\\n", "\n"), line.Substring(tab + 1).Replace("\\n", "\n"));
            }
        }

        // ── 글꼴 ──────────────────────────────────────────────
        private static void PatchFonts()
        {
            try
            {
                if (!Alive(_font))
                {
                    PatchedFonts.Clear();
                    _font = Keep(TMP_FontAsset.CreateFontAsset(FontPath, 0, 64, 6,
                        UnityEngine.TextCore.LowLevel.GlyphRenderMode.SDFAA, 4096, 4096));
                    if (_font == null) throw new Exception("글꼴을 불러오지 못함: " + FontPath);
                    _font.name = "YuhanMod Korean";
                    AddFallback(TMP_Settings.fallbackFontAssets, _font);
                }
                // Jua 에 없는 드문 글자는 윈도우 기본 글꼴로 메운다(없어도 무방).
                if (!_osTried || (_osFont != null && !Alive(_osFont)))
                {
                    _osTried = true;
                    try { _osFont = Keep(TMP_FontAsset.CreateFontAsset("Malgun Gothic", "Regular", 64)); }
                    catch (Exception e) { _osFont = null; Debug.LogWarning("[YuhanMod] 맑은 고딕 사용 불가: " + e.Message); }
                }
                foreach (TMP_FontAsset f in Resources.FindObjectsOfTypeAll<TMP_FontAsset>())
                {
                    if (f == _font || f == _osFont || !PatchedFonts.Add(f)) continue;
                    if (f.fallbackFontAssetTable == null) f.fallbackFontAssetTable = new List<TMP_FontAsset>();
                    f.fallbackFontAssetTable.RemoveAll(x => x == null);
                    AddFallback(f.fallbackFontAssetTable, _font);
                    if (_osFont != null) AddFallback(f.fallbackFontAssetTable, _osFont);
                }
            }
            catch (Exception e) { Debug.LogError("[YuhanMod] 글꼴 적용 실패: " + e); }
        }

        private static void AddFallback(List<TMP_FontAsset> list, TMP_FontAsset f)
        {
            if (list != null && !list.Contains(f)) list.Add(f);
        }

        /// <summary>실행 중에 만든 글꼴의 재질·텍스처는 씬 전환 때 "미사용"으로 지워지므로 붙잡아 둔다.</summary>
        private static TMP_FontAsset Keep(TMP_FontAsset f)
        {
            if (f == null) return null;
            f.hideFlags = HideFlags.HideAndDontSave;
            if (f.material != null) f.material.hideFlags = HideFlags.HideAndDontSave;
            foreach (Texture2D t in f.atlasTextures)
                if (t != null) t.hideFlags = HideFlags.HideAndDontSave;
            // 아틀라스가 늘어나면 새 텍스처는 보호되지 않으므로 한 장(4096)만 쓴다. 한글 약 2천 자가 들어간다.
            f.isMultiAtlasTexturesEnabled = false;
            return f;
        }

        private static bool Alive(TMP_FontAsset f)
        {
            return f != null && f.material != null && f.atlasTexture != null
                && f.material.GetTexture(ShaderUtilities.ID_MainTex) != null;
        }

        /// <summary>
        /// 보조 글꼴의 텍스처가 사라져 있으면 원본은 예외를 던지고, 그게 로딩 도중이면 로딩이 멈춘다.
        /// 그때는 원래 글꼴의 재질을 그대로 써서 글자만 안 보이고 게임은 계속되게 한다.
        /// </summary>
        private static bool FallbackMaterialPrefix(Material sourceMaterial, Material targetMaterial, ref Material __result)
        {
            if (targetMaterial != null && targetMaterial.GetTexture(ShaderUtilities.ID_MainTex) != null) return true;
            __result = sourceMaterial;
            return false;
        }

        // ── 번역 ──────────────────────────────────────────────
        private static bool HasCjk(string s)
        {
            for (int i = 0; i < s.Length; i++)
            {
                char c = s[i];
                if (c >= '\u3040' && c <= '\u30ff' || c >= '\u3400' && c <= '\u9fff') return true;
            }
            return false;
        }

        /// <summary>중국어 원문 → 한국어. 모르는 글이면 null.</summary>
        public static string Lookup(string zh)
        {
            if (string.IsNullOrEmpty(zh)) return null;
            string ko;
            if (Exact.TryGetValue(zh, out ko)) return ko;
            string trimmed = zh.Trim();
            return trimmed.Length != zh.Length && Exact.TryGetValue(trimmed, out ko) ? ko : null;
        }

        /// <summary>화면에 직접 박혀 있는 중국어용. 정확히 일치하는 글 → 패턴 순으로 찾는다.</summary>
        public static string Translate(string s)
        {
            string hit;
            if (Cache.TryGetValue(s, out hit)) return hit;
            hit = Lookup(s);
            if (hit == null)
            {
                string t = s;
                foreach (KeyValuePair<Regex, string> p in Patterns)
                    t = p.Key.Replace(t, p.Value);
                hit = t;
            }
            if (Cache.Count > 4000) Cache.Clear();
            Cache[s] = hit;
            return hit;
        }

        private static void ReloadPrefix(GameLanguage lang, LocLangFile ____merged, GameLanguage ____loaded, out bool __state)
        {
            __state = lang == GameLanguage.English && (____loaded != lang || ____merged.Sections.Count == 0);
        }

        /// <summary>게임이 읽은 영어 위에 한국어를 덮는다. 사용자가 Mods\Localization\en.csv 로 고친 글은 다시 맨 위에 올린다.</summary>
        private static void ReloadPostfix(LocLangFile ____merged, bool __state)
        {
            if (!__state) return;
            ____merged.MergeFrom(LocLangFile.Parse(Files.Text("en.csv")));
            IEnumerable<string> paths = (IEnumerable<string>)AccessTools.Method(typeof(LocLangDatabase), "GetLoadPaths")
                .Invoke(null, new object[] { LocLangPaths.FileName(GameLanguage.English) });
            foreach (string path in paths)
                if (!path.StartsWith(Application.streamingAssetsPath, StringComparison.Ordinal) && File.Exists(path))
                    ____merged.MergeFrom(LocLangFile.Parse(File.ReadAllText(path)));
        }

        private static void PickPostfix(string zh, ref string __result)
        {
            if (Active) __result = Lookup(zh) ?? __result;
        }

        private static void ResolvePostfix(LocalizedString __instance, GameLanguage? lang, ref string __result)
        {
            if ((lang ?? LocalizationManager.Current) == GameLanguage.English)
                __result = Lookup(__instance.zh) ?? __result;
        }

        /// <summary>밭과 요리 화면의 글은 언어 파일을 거치지 않고 코드에 든 영어를 쓴다. 언어 파일의 한국어로 바꾼다.</summary>
        private static void FallbackPostfix(string key, ref LocalizedString __result)
        {
            string ko;
            if (Active && LocLangDatabase.TryGetUi(key, out ko)) __result.en = ko;
        }

        private static void TextPrefix(ref string value)
        {
            if (!string.IsNullOrEmpty(value) && Active && HasCjk(value)) value = Translate(value);
        }

        private static void TmpEnable(TextMeshProUGUI __instance)
        {
            string s = __instance.text;
            if (!string.IsNullOrEmpty(s) && Active && HasCjk(s)) __instance.text = s;
        }

        private static void UiTextEnable(Text __instance)
        {
            string s = __instance.text;
            if (!string.IsNullOrEmpty(s) && Active && HasCjk(s)) __instance.text = s;
        }
    }
}
