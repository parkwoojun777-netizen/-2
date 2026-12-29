using System;
using System.Collections.Generic;
using System.Globalization;
using System.IO;
using UnityEngine;

namespace YuhanMod
{
    /// <summary>Mods\YuhanMod 에 있는 설정 파일. "이름 = 숫자" 줄만 읽는다.</summary>
    internal sealed class Ini
    {
        private readonly Dictionary<string, string> _values = new Dictionary<string, string>(StringComparer.OrdinalIgnoreCase);

        public Ini(string file)
        {
            foreach (string line in File.ReadAllLines(Files.Extract(file)))
            {
                int eq = line.IndexOf('=');
                if (eq > 0 && line[0] != '#') _values[line.Substring(0, eq).Trim()] = line.Substring(eq + 1).Trim();
            }
        }

        /// <summary>빠졌거나 잘못 적은 값은 v를 그대로 둔다.</summary>
        public void Read(string key, ref float v, float max = 600f)
        {
            string s; float f;
            if (_values.TryGetValue(key, out s) && float.TryParse(s, NumberStyles.Float, CultureInfo.InvariantCulture, out f) && f >= 0f) v = Mathf.Min(f, max);
        }
    }
}
