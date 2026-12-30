using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Text;
using UnityEngine;

namespace YuhanMod
{
    /// <summary>모드가 새로 넣는 모형과 그림(mod/art에서 만든 것)을 게임에서 쓸 수 있게 한다.</summary>
    internal static class Art
    {
        private static readonly Dictionary<string, Mesh> Meshes = new Dictionary<string, Mesh>();
        private static readonly Dictionary<Color, Material> Withered = new Dictionary<Color, Material>();
        private static Material _solid, _leaf;
        private static Texture2D _atlas;

        /// <summary>게임의 재질 가운데 무늬가 없는 것을 베낀다. 게임에 들어 있는 셰이더 조합만 쓸 수 있어서 키워드가 같아야 한다.</summary>
        private static Material Copy(string name, bool twoSided)
        {
            Material from = Resources.FindObjectsOfTypeAll<Material>().First(m => m.shader.name == "HDRP/Lit"
                && !m.IsKeywordEnabled("_SURFACE_TYPE_TRANSPARENT") && m.IsKeywordEnabled("_DOUBLESIDED_ON") == twoSided
                && !m.IsKeywordEnabled("_NORMALMAP") && !m.IsKeywordEnabled("_MASKMAP") && !m.IsKeywordEnabled("_ALPHATEST_ON") && !m.IsKeywordEnabled("_EMISSIVE_COLOR_MAP"));
            Material to = new Material(from) { name = name, hideFlags = HideFlags.HideAndDontSave };
            Paint(to, Atlas, Color.white, 0.2f);
            to.SetFloat("_Metallic", 0f);
            to.SetColor("_EmissiveColor", Color.black);
            if (twoSided)
            {
                // 잎 뒷면이 까맣게 나오지 않게 앞면과 같은 빛을 받게 한다
                to.SetFloat("_DoubleSidedNormalMode", 2f);
                to.SetVector("_DoubleSidedConstants", new Vector4(1f, 1f, 1f, 0f));
            }
            return to;
        }

        private static void Paint(Material m, Texture map, Color color, float gloss)
        {
            foreach (string s in new[] { "_BaseColorMap", "_MainTex" })
            {
                m.SetTexture(s, map);
                m.SetTextureScale(s, Vector2.one);
                m.SetTextureOffset(s, Vector2.zero);
            }
            m.SetColor("_BaseColor", color);
            m.SetColor("_Color", color);
            m.SetFloat("_Smoothness", gloss);
        }

        private static Texture2D Atlas => _atlas != null ? _atlas : _atlas = Picture("atlas.png", true);
        public static Material Solid => _solid != null ? _solid : _solid = Copy("YuhanMod 단단한 것", false);
        public static Material Leaf => _leaf != null ? _leaf : _leaf = Copy("YuhanMod 잎", true);

        /// <summary>반들반들한 슬라임 몸. 빛이 속까지 드는 것처럼 아래는 밝고 위로 갈수록 진하다.</summary>
        public static Material Jelly(Color color)
        {
            Texture2D shade = new Texture2D(1, 32, TextureFormat.RGBA32, false) { wrapMode = TextureWrapMode.Clamp, hideFlags = HideFlags.HideAndDontSave };
            for (int y = 0; y < 32; y++)
                shade.SetPixel(0, y, y < 14 ? Color.Lerp(Color.Lerp(color, Color.white, 0.35f), color, y / 14f) : Color.Lerp(color, Color.Lerp(color, Color.black, 0.2f), (y - 14) / 17f));
            shade.Apply();
            Material m = Copy("YuhanMod 젤리", false);
            Paint(m, shade, Color.white, 0.85f);
            return m;
        }

        /// <summary>무늬 없는 한 가지 색.</summary>
        public static Material Plain(Color color)
        {
            Material m = Copy("YuhanMod 단색", false);
            Paint(m, Texture2D.whiteTexture, color, 0.2f);
            return m;
        }

        /// <summary>시든 작물에 씌울 재질.</summary>
        public static Material Wither(Color tint)
        {
            Material m;
            if (Withered.TryGetValue(tint, out m) && m != null) return m;
            m = new Material(Leaf) { name = "YuhanMod 시든 잎", hideFlags = HideFlags.HideAndDontSave };
            m.SetColor("_BaseColor", tint);
            m.SetColor("_Color", tint);
            return Withered[tint] = m;
        }

        public static Texture2D Picture(string name, bool mips)
        {
            Texture2D t = new Texture2D(2, 2, TextureFormat.RGBA32, mips) { name = "YuhanMod " + name, wrapMode = TextureWrapMode.Clamp, anisoLevel = mips ? 4 : 1, hideFlags = HideFlags.HideAndDontSave };
            if (!t.LoadImage(Files.Bytes(name), true)) throw new InvalidDataException(name);
            return t;
        }

        /// <summary>한 줄에 across칸씩 그린 그림(mod/art/icons.js)에서 i번째 칸.</summary>
        public static Sprite Icon(Texture2D sheet, int i, int across = 3)
        {
            int cell = sheet.width / across;
            Sprite s = Sprite.Create(sheet, new Rect(i % across * cell, sheet.height - (i / across + 1) * cell, cell, cell), new Vector2(0.5f, 0.5f), 100f, 0, SpriteMeshType.FullRect);
            s.hideFlags = HideFlags.HideAndDontSave;
            return s;
        }

        /// <summary>models.bin 안의 모형 하나. 이름은 mod/art/models.py에 있다.</summary>
        public static Mesh Shape(string name)
        {
            if (Meshes.Count == 0) Load();
            return Meshes[name];
        }

        public static GameObject Make(string shape, Material mat, Transform parent, Vector3 at = default(Vector3), float yaw = 0f)
        {
            GameObject go = new GameObject(shape);
            go.transform.SetParent(parent, false);
            go.transform.localPosition = at;
            go.transform.localRotation = Quaternion.Euler(0f, yaw, 0f);
            go.AddComponent<MeshFilter>().sharedMesh = Shape(shape);
            go.AddComponent<MeshRenderer>().sharedMaterial = mat;
            return go;
        }

        private static void Load()
        {
            using (BinaryReader r = new BinaryReader(new MemoryStream(Files.Bytes("models.bin"))))
            {
                Mesh[] parts = new Mesh[r.ReadInt32()];
                for (int i = 0; i < parts.Length; i++) parts[i] = Keep(ReadPart(r, Name(r)));
                // 작물의 한 단계는 같은 포기를 여러 번 놓은 것이다. 그리는 횟수를 줄이려고 하나로 합친다
                for (int n = r.ReadInt32(); n > 0; n--)
                {
                    Mesh set = new Mesh { name = Name(r) };
                    CombineInstance[] all = new CombineInstance[r.ReadInt32()];
                    for (int i = 0; i < all.Length; i++)
                    {
                        all[i].mesh = parts[r.ReadInt32()];
                        Vector3 at = Vector(r);
                        float yaw = r.ReadSingle(), pitch = r.ReadSingle(), roll = r.ReadSingle();
                        all[i].transform = Matrix4x4.TRS(at, Quaternion.Euler(pitch, yaw, roll), Vector3.one * r.ReadSingle());
                    }
                    set.CombineMeshes(all, true, true);
                    Keep(set);
                }
            }
        }

        private static Mesh Keep(Mesh m)
        {
            m.hideFlags = HideFlags.HideAndDontSave;
            return Meshes[m.name] = m;
        }

        private static string Name(BinaryReader r) => Encoding.UTF8.GetString(r.ReadBytes(r.ReadInt32()));
        private static Vector3 Vector(BinaryReader r) => new Vector3(r.ReadSingle(), r.ReadSingle(), r.ReadSingle());

        /// <summary>좌표는 상자 안의 위치를 0~65535로 적은 것이다. (mod/art/build.py의 pack)</summary>
        private static Mesh ReadPart(BinaryReader r, string name)
        {
            Vector3[] v = new Vector3[r.ReadInt32()], n = new Vector3[v.Length];
            Vector2[] uv = new Vector2[v.Length];
            int[] f = new int[r.ReadInt32()];
            Vector3 lo = Vector(r), size = Vector(r);
            for (int i = 0; i < v.Length; i++) v[i] = lo + Vector3.Scale(size, new Vector3(r.ReadUInt16(), r.ReadUInt16(), r.ReadUInt16())) / 65535f;
            for (int i = 0; i < v.Length; i++) n[i] = new Vector3(r.ReadSByte(), r.ReadSByte(), r.ReadSByte()).normalized;
            for (int i = 0; i < v.Length; i++) uv[i] = new Vector2(r.ReadUInt16(), r.ReadUInt16()) / 65535f;
            for (int i = 0; i < f.Length; i++) f[i] = r.ReadUInt16();
            Mesh m = new Mesh { name = name, vertices = v, normals = n, uv = uv, triangles = f };
            m.RecalculateTangents();
            return m;
        }
    }
}
