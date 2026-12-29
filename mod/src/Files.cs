using System;
using System.IO;
using System.Text;
using UnityEngine;

namespace YuhanMod
{
    /// <summary>모드 DLL 안에 들어 있는 번역, 글꼴, 기본 설정을 꺼내 쓴다.</summary>
    internal static class Files
    {
        /// <summary>사용자가 고칠 수 있는 파일을 두는 곳: 게임 폴더의 Mods\YuhanMod</summary>
        private static string Dir => Path.Combine(Path.Combine(Directory.GetParent(Application.dataPath).FullName, "Mods"), "YuhanMod");

        public static byte[] Bytes(string name)
        {
            using (Stream s = typeof(Files).Assembly.GetManifestResourceStream(name))
            {
                byte[] b = new byte[s.Length];
                for (int n = 0; n < b.Length;) n += s.Read(b, n, b.Length - n);
                return b;
            }
        }

        public static string Text(string name) => Encoding.UTF8.GetString(Bytes(name));

        /// <summary>사용자가 Mods\YuhanMod 에 둔 파일의 내용. 없으면 빈 글.</summary>
        public static string UserText(string name)
        {
            string path = Path.Combine(Dir, name);
            return File.Exists(path) ? File.ReadAllText(path) : "";
        }

        /// <summary>디스크에 있어야 쓸 수 있는 파일을 꺼내고 경로를 준다. 이미 있으면 그대로 두고, 게임 폴더에 못 쓰면 임시 폴더에 둔다.</summary>
        public static string Extract(string name)
        {
            string path = Path.Combine(Dir, name);
            if (File.Exists(path)) return path;
            try { return Write(path, name); }
            catch (Exception e) { Debug.LogWarning("[YuhanMod] 게임 폴더에 쓸 수 없어 임시 폴더를 씀: " + e.Message); }
            return Write(Path.Combine(Path.Combine(Application.temporaryCachePath, "YuhanMod"), name), name);
        }

        private static string Write(string path, string name)
        {
            Directory.CreateDirectory(Path.GetDirectoryName(path));
            // 쓰다가 꺼져도 반쪽짜리 파일이 남지 않게 다른 이름으로 쓴 뒤 바꾼다
            string part = path + ".part";
            File.WriteAllBytes(part, Bytes(name));
            File.Delete(path);
            File.Move(part, path);
            return path;
        }
    }
}
