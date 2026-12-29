// 모드 DLL 하나를 게임에 원래 있는 DLL 안에 넣고, 게임이 켜질 때 스스로 불러오게 한다.
//   embed <원본 Unity.AI.Navigation.dll> <YuhanMod.Core.dll> <출력 dll>
// 이 DLL을 고른 이유: 게임이 첫 씬 전에 부르는 함수가 있고, 작고, 게임 자체 코드가 아니라 버전이 바뀌어도 잘 안 변한다.
using Mono.Cecil;
using Mono.Cecil.Cil;

const string Resource = "YuhanMod";

using ModuleDefinition m = ModuleDefinition.ReadModule(args[0]);
if (m.Resources.Any(r => r.Name == Resource)) throw new Exception("이미 모드가 들어 있습니다. 원본 DLL에서 실행하세요.");
m.Resources.Add(new EmbeddedResource(Resource, ManifestResourceAttributes.Private, File.ReadAllBytes(args[1])));

TypeDefinition host = m.GetType("Unity.AI.Navigation.NavMeshLink");
MethodDefinition start = host.Methods.Single(x => x.Name == "ClearTrackedList" && x.IsStatic && !x.HasParameters);

IMetadataScope core = m.TypeSystem.CoreLibrary;
TypeReference Sys(string ns, string name, bool value = false) => new(ns, name, m, core, value);
MethodReference Call(TypeReference type, string name, TypeReference ret, bool inst, params TypeReference[] args)
{
    MethodReference r = new(name, ret, type) { HasThis = inst };
    foreach (TypeReference a in args) r.Parameters.Add(new ParameterDefinition(a));
    return r;
}
TypeReference type = Sys("System", "Type"), asm = Sys("System.Reflection", "Assembly"), stream = Sys("System.IO", "Stream"),
    folder = Sys("System.IO", "Directory"), info = Sys("System.Reflection", "MethodInfo"), any = Sys("System.Reflection", "MethodBase"), ex = Sys("System", "Exception");
TypeReference str = m.TypeSystem.String, obj = m.TypeSystem.Object, i4 = m.TypeSystem.Int32;
ArrayType bytes = new(m.TypeSystem.Byte);
TypeReference debug = new("UnityEngine", "Debug", m, m.AssemblyReferences.Single(a => a.Name == "UnityEngine.CoreModule"));

// static void LoadYuhanMod() {
//   string cwd = Directory.GetCurrentDirectory();
//   try {
//     Directory.SetCurrentDirectory(Environment.SystemDirectory);
//     Stream s = typeof(NavMeshLink).Assembly.GetManifestResourceStream("YuhanMod");
//     byte[] b = new byte[s.Length]; s.Read(b, 0, b.Length);
//     Assembly.Load(b).GetType("YuhanMod.Boot").GetMethod("Init").Invoke(null, null);
//   } catch (Exception e) { Debug.LogException(e); }
//   Directory.SetCurrentDirectory(cwd);
// }
// 현재 폴더를 잠깐 바꾸는 이유: Mono는 메모리에서 불러온 어셈블리에 현재 폴더를 윈도우 언어의 문자표로 적어 둔다.
// 게임 폴더 이름(丰穣喵免费版)처럼 한글이나 한자가 있으면 그 어셈블리의 GetName()이 예외를 내고, Harmony가 켜지지 않는다.
MethodDefinition load = new("LoadYuhanMod", MethodAttributes.Private | MethodAttributes.Static | MethodAttributes.HideBySig, m.TypeSystem.Void);
host.Methods.Add(load);
load.Body.InitLocals = true;
load.Body.Variables.Add(new VariableDefinition(stream));
load.Body.Variables.Add(new VariableDefinition(bytes));
load.Body.Variables.Add(new VariableDefinition(str));
MethodReference setCwd = Call(folder, "SetCurrentDirectory", m.TypeSystem.Void, false, str);
ILProcessor il = load.Body.GetILProcessor();
Instruction end = il.Create(OpCodes.Ldloc_2), handler = il.Create(OpCodes.Call, Call(debug, "LogException", m.TypeSystem.Void, false, ex));
il.Emit(OpCodes.Call, Call(folder, "GetCurrentDirectory", str, false));
il.Emit(OpCodes.Stloc_2);
Instruction first = il.Create(OpCodes.Call, Call(Sys("System", "Environment"), "get_SystemDirectory", str, false));
il.Append(first);
il.Emit(OpCodes.Call, setCwd);
il.Emit(OpCodes.Ldtoken, host);
il.Emit(OpCodes.Call, Call(type, "GetTypeFromHandle", type, false, Sys("System", "RuntimeTypeHandle", true)));
il.Emit(OpCodes.Callvirt, Call(type, "get_Assembly", asm, true));
il.Emit(OpCodes.Ldstr, Resource);
il.Emit(OpCodes.Callvirt, Call(asm, "GetManifestResourceStream", stream, true, str));
il.Emit(OpCodes.Stloc_0);
il.Emit(OpCodes.Ldloc_0);
il.Emit(OpCodes.Callvirt, Call(stream, "get_Length", m.TypeSystem.Int64, true));
il.Emit(OpCodes.Conv_Ovf_I);
il.Emit(OpCodes.Newarr, m.TypeSystem.Byte);
il.Emit(OpCodes.Stloc_1);
il.Emit(OpCodes.Ldloc_0);
il.Emit(OpCodes.Ldloc_1);
il.Emit(OpCodes.Ldc_I4_0);
il.Emit(OpCodes.Ldloc_1);
il.Emit(OpCodes.Ldlen);
il.Emit(OpCodes.Conv_I4);
il.Emit(OpCodes.Callvirt, Call(stream, "Read", i4, true, bytes, i4, i4));
il.Emit(OpCodes.Pop);
il.Emit(OpCodes.Ldloc_1);
il.Emit(OpCodes.Call, Call(asm, "Load", asm, false, bytes));
il.Emit(OpCodes.Ldstr, "YuhanMod.Boot");
il.Emit(OpCodes.Callvirt, Call(asm, "GetType", type, true, str));
il.Emit(OpCodes.Ldstr, "Init");
il.Emit(OpCodes.Call, Call(type, "GetMethod", info, true, str));
il.Emit(OpCodes.Ldnull);
il.Emit(OpCodes.Ldnull);
il.Emit(OpCodes.Callvirt, Call(any, "Invoke", obj, true, obj, new ArrayType(obj)));
il.Emit(OpCodes.Pop);
il.Emit(OpCodes.Leave, end);
il.Append(handler);
il.Emit(OpCodes.Leave, end);
il.Append(end);
il.Emit(OpCodes.Call, setCwd);
il.Emit(OpCodes.Ret);
load.Body.ExceptionHandlers.Add(new ExceptionHandler(ExceptionHandlerType.Catch)
{ TryStart = first, TryEnd = handler, HandlerStart = handler, HandlerEnd = end, CatchType = ex });

start.Body.GetILProcessor().InsertBefore(start.Body.Instructions[0], Instruction.Create(OpCodes.Call, load));
m.Write(args[2]);
Console.WriteLine($"{Path.GetFileName(args[2])}: {new FileInfo(args[0]).Length:N0} -> {new FileInfo(args[2]).Length:N0} bytes");
