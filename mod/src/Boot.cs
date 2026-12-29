using System;
using System.Reflection;

namespace YuhanMod
{
    /// <summary>
    /// 게임 DLL에 심은 코드가 이 모드를 메모리에 올린 뒤 처음 부르는 곳.
    /// Harmony도 모드 안에 들어 있으므로, 그것을 쓰는 코드(Entry)가 돌기 전에 찾는 길을 알려 준다.
    /// </summary>
    public static class Boot
    {
        private static Assembly _harmony;

        public static void Init()
        {
            AppDomain.CurrentDomain.AssemblyResolve += Resolve;
            Entry.Init();
        }

        private static Assembly Resolve(object sender, ResolveEventArgs e)
        {
            if (new AssemblyName(e.Name).Name != "0Harmony") return null;
            return _harmony ?? (_harmony = Assembly.Load(Files.Bytes("0Harmony.dll")));
        }
    }
}
