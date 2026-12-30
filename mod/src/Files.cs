using System;
using System.IO;
using System.Linq;
using System.Security.Cryptography;
using System.Text;
using UnityEngine;

namespace YuhanMod
{
    /// <summary>모드 DLL 안에 들어 있는 번역, 글꼴, 기본 설정을 꺼내 쓴다.</summary>
    internal static class Files
    {
        /// <summary>예전 판이 써 둔 처음 파일의 SHA-1. 사용자가 고치지 않은 파일이므로 새 판의 것으로 바꿔도 된다.</summary>
        private static readonly string[] Old =
        {
            "006b80f08501741c1b99f74473af79cd17aabb85", "67ce14327d2ccc2b0da4b0212e2f5bcb67dd9317", // Extras.ini
            "61910d68e2348bad39fae18d169137ac93bda334", "39b4dc6139df139a4f98d03c564c81b15e455cef"  // Lines.txt
        };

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

        /// <summary>
        /// 디스크에 있어야 쓸 수 있는 파일을 꺼내고 경로를 준다. 이미 있으면 그대로 두되, 예전 판의 것을 고치지 않고 둔 파일은 새로 쓴다.
        /// 게임 폴더에 못 쓰면 임시 폴더에 둔다.
        /// </summary>
        public static string Extract(string name)
        {
            string path = Path.Combine(Dir, name);
            try { return File.Exists(path) && !Old.Contains(Hash(path)) ? path : Write(path, name); }
            catch (Exception e) { Debug.LogWarning("[YuhanMod] 게임 폴더에 쓸 수 없어 임시 폴더를 씀: " + e.Message); }
            return Write(Path.Combine(Path.Combine(Application.temporaryCachePath, "YuhanMod"), name), name);
        }

        private static string Hash(string path)
        {
            using (SHA1 h = SHA1.Create()) return string.Concat(h.ComputeHash(File.ReadAllBytes(path)).Select(b => b.ToString("x2")));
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
