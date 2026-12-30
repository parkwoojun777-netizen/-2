using System;
using AntiCheat;
using Cooking.Farming;
using Narrative;
using Shopping;
using UnityEngine;
using UnityEngine.SceneManagement;

namespace YuhanMod
{
    /// <summary>새로 넣는 물건(씨앗 상자, 화장실, 몬스터)을 게임 세계에 놓는다.</summary>
    internal static class World
    {
        /// <summary>세계가 열릴 때마다 한 번 불린다. 여기서 만든 것은 그 씬과 함께 사라진다.</summary>
        public static event Action Opened;

        public static void Install()
        {
            SceneManager.sceneLoaded += (scene, mode) =>
            {
                if (UnityEngine.Object.FindAnyObjectByType<FieldControllerC>() != null) new GameObject("YuhanMod.World").AddComponent<Opener>();
            };
        }

        /// <summary>다른 물건들이 모두 깨어나고 땅의 충돌체가 준비된 뒤에 놓으려고 한 박자 늦춘다.</summary>
        private sealed class Opener : MonoBehaviour
        {
            private void Start()
            {
                if (Opened != null)
                    foreach (Action a in Opened.GetInvocationList())
                        try { a(); }
                        catch (Exception e) { Debug.LogError("[YuhanMod] 세계에 놓지 못함: " + e); }
                Destroy(gameObject);
            }
        }

        /// <summary>그 자리의 땅. 건물이나 나무 위가 아니라 지형 위다.</summary>
        public static Vector3 Ground(float x, float z)
        {
            if (_land == null || _land.Length == 0 || _land[0] == null) _land = UnityEngine.Object.FindObjectsByType<TerrainCollider>();
            Ray down = new Ray(new Vector3(x, 300f, z), Vector3.down);
            RaycastHit hit;
            foreach (TerrainCollider t in _land)
                if (t.Raycast(down, out hit, 600f)) return hit.point;
            return new Vector3(x, 0f, z);
        }

        private static TerrainCollider[] _land;

        /// <summary>물건을 준다. 가방이 모자라면 창고에, 창고도 모자라면 발밑에 놓는다.</summary>
        public static void Give(ItemSO item, int amount, Vector3 at)
        {
            using (ProvenanceLedger.Source("YuhanMod")) // 게임의 획득 기록에 모드가 준 것이라고 남긴다
            {
                if (Farm.Room(PlayerRuntimeHub.Inventory, item, false) >= amount) PlayerRuntimeHub.TryAddItem(item, amount);
                else if (Farm.Room(WarehouseSystem.Get(), item, false) >= amount)
                    using (PlayerRuntimeHub.WarehouseFirst()) PlayerRuntimeHub.TryAddItem(item, amount);
                else ItemWorldDropC.Drop(item, amount, at);
            }
        }

        /// <summary>메뉴나 가게, 대화, 연출이 화면을 차지하고 있는지.</summary>
        public static bool ScreenBusy => PlayerInputGate.Hard || PlayerInputGate.UiModal || ShopInputBlock.Open || StoryGate.CinematicActive || StoryGate.DialogueOpen;

        /// <summary>지금 플레이어가 자유롭게 움직이고 단추를 쓸 수 있는지.</summary>
        public static bool PlayerFree => PlayerRuntimeHub.Player != null && PlayerInputGate.KeyboardFree && !ScreenBusy
            && !PlayerInputGate.Frozen(PlayerRuntimeHub.Status) && !PlayerRuntimeHub.Status.dead && PlayerRuntimeHub.Status.canControl;
    }

    /// <summary>가까이 가서 E로 쓰는 물건.</summary>
    internal sealed class Usable : MonoBehaviour
    {
        public float Radius = 1.5f;
        public string Label;    // 안내 글. null이면 지금은 쓸 수 없다
        public Action Use;

        private bool _shown;

        private void Update()
        {
            bool can = Label != null && World.PlayerFree && (PlayerRuntimeHub.Player.transform.position - transform.position).sqrMagnitude < Radius * Radius;
            if (can) StoryWorldPrompt.Show(this, "[E]", Label);
            else if (_shown) StoryWorldPrompt.Hide(this);
            _shown = can;
            if (can && Input.GetKeyDown(KeyCode.E)) Use();
        }

        private void OnDisable()
        {
            if (_shown) StoryWorldPrompt.Hide(this);
            _shown = false;
        }
    }

    /// <summary>밭 앞의 씨앗 상자. 새 작물을 조금씩 나눠 준다. 게임을 켤 때와 날이 밝을 때 다시 찬다.</summary>
    internal static class SeedBox
    {
        private static Usable _box;
        private static GameObject _fill;
        private static int _day;

        public static event Action Taken;

        public static void Install()
        {
            if (Extras.SeedBox < 1f) return;
            World.Opened += Place;
            WorldClock.OnPhaseChanged += phase => { if (phase <= DayPhase.白天 && WorldClock.Day != _day) Refill(); }; // 새벽이나 낮이 되었을 때 하루에 한 번
        }

        private static void Place()
        {
            GameObject box = new GameObject("YuhanMod.SeedBox");
            box.transform.SetPositionAndRotation(World.Ground(-145.1f, -51.7f), Quaternion.Euler(0f, 172f, 0f));
            box.AddComponent<BoxCollider>().size = new Vector3(0.8f, 0.5f, 0.52f);
            box.GetComponent<BoxCollider>().center = new Vector3(0f, 0.2f, 0f);
            Art.Make("crate", Art.Solid, box.transform);
            _fill = Art.Make("crate_fill", Art.Leaf, box.transform);
            _box = box.AddComponent<Usable>();
            _box.Use = Take;
            Refill();
        }

        private static void Refill()
        {
            if (_box == null) return;
            _day = WorldClock.Day;
            _box.Label = "씨앗 받기";
            _fill.SetActive(true);
        }

        private static void Take()
        {
            _box.Label = null;
            _fill.SetActive(false);
            int n = Mathf.RoundToInt(Extras.SeedBox);
            foreach (Crops.Crop c in Crops.All) World.Give(c.Item, n, _box.transform.position);
            HeadText.Show("새 작물을 " + n + "개씩 받았다!", 2.5f);
            Taken?.Invoke();
        }
    }
}
