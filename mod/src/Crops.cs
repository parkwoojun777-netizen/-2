using System;
using System.Collections.Generic;
using System.Linq;
using Cooking;
using Cooking.Farming;
using HarmonyLib;
using Shopping;
using UnityEngine;

namespace YuhanMod
{
    /// <summary>
    /// 새 작물 여섯 가지. 감자처럼 수확물을 그대로 심고, 팔고, 먹는다.
    /// 게임의 감자를 베껴 숫자와 모양만 바꾸므로 밭, 가방, 가게, 저장은 게임이 하던 대로 처리한다.
    /// </summary>
    internal static class Crops
    {
        internal sealed class Crop
        {
            public string Name, Model, About, Category;
            public int Price, Stack = 8, Size = 1, Min, Max;
            public float Grow;                 // 다 자라는 시간(초). Farm.ini의 GrowSpeed로 더 빨라진다
            public float Full, Gas, Urge;      // 생으로 먹을 때 포만감, 가스, 배설 욕구
            public IngredientBuffType Buff;    // 생으로 먹을 때 붙는 효과
            public BuffValueMode Mode;
            public float Value, Seconds;
            public ItemDefinitionSO Item, Seed;
        }

        internal static readonly Crop[] All =
        {
            new Crop { Name = "당근", Model = "carrot", Category = "根菜", Price = 4, Grow = 480, Min = 4, Max = 6, Full = 8, Gas = 4, Urge = 3, Buff = IngredientBuffType.移动速度, Mode = BuffValueMode.百分比, Value = 8, Seconds = 60, About = "아삭아삭하고 달콤하다. 그냥 먹으면 한동안 발걸음이 가벼워진다." },
            new Crop { Name = "토마토", Model = "tomato", Category = "果菜", Price = 4, Grow = 720, Min = 5, Max = 8, Full = 7, Gas = 2, Urge = 4, Buff = IngredientBuffType.生命回复, Value = 1, Seconds = 20, About = "햇볕을 듬뿍 받아 새빨갛다. 그냥 먹으면 체력이 조금씩 차오른다." },
            new Crop { Name = "딸기", Model = "strawberry", Category = "果菜", Price = 3, Grow = 540, Min = 6, Max = 9, Full = 5, Gas = 1, Urge = 2, Buff = IngredientBuffType.魔力回复, Value = 1, Seconds = 20, About = "한입에 쏙 들어가는 새콤달콤한 딸기. 그냥 먹으면 마력이 조금씩 차오른다." },
            new Crop { Name = "옥수수", Model = "corn", Category = "谷物", Price = 8, Grow = 900, Min = 3, Max = 5, Full = 14, Gas = 12, Urge = 6, Buff = IngredientBuffType.力量, Value = 2, Seconds = 60, About = "알이 꽉 찬 옥수수. 그냥 먹으면 든든해서 한동안 힘이 세진다." },
            new Crop { Name = "호박", Model = "pumpkin", Category = "果菜", Price = 20, Stack = 4, Size = 2, Grow = 1200, Min = 2, Max = 3, Full = 30, Gas = 10, Urge = 8, Buff = IngredientBuffType.防御力, Value = 3, Seconds = 60, About = "묵직하고 큼직한 호박. 그냥 먹으면 배가 아주 부르고 한동안 몸이 튼튼해진다." },
            new Crop { Name = "양배추", Model = "cabbage", Category = "叶菜", Price = 7, Grow = 600, Min = 3, Max = 4, Full = 9, Gas = 40, Urge = 10, About = "겹겹이 꽉 찬 양배추. 먹으면 뱃속에 가스가 금방 찬다." },
        };

        private const string Store = "杂货铺"; // 마을 잡화점

        private static ItemDefinitionSO _potato;
        public static ItemDefinitionSO Potato => _potato != null ? _potato : _potato = Array.Find(Resources.FindObjectsOfTypeAll<ItemDefinitionSO>(), i => i.name == "马铃薯");

        public static void Install(Harmony h)
        {
            h.Patch(AccessTools.Method(typeof(ShopRuntime), "Awake"), prefix: new HarmonyMethod(typeof(Crops), nameof(ShopAwakePrefix)));
            h.Patch(AccessTools.Method(typeof(ShopRuntime), "Start"), postfix: new HarmonyMethod(typeof(Crops), nameof(ShopStartPostfix)));
            h.Patch(AccessTools.Method(typeof(CropSlotC), "WitheredOf"), postfix: new HarmonyMethod(typeof(Crops), nameof(WitheredPostfix)));
        }

        // ── 물건 만들기 ───────────────────────────────────────
        /// <summary>가게는 저장을 읽기 전에 깨어난다. 그때 만들어 두어야 저장된 새 작물도 되살아난다.</summary>
        private static void ShopAwakePrefix(ShopRuntime __instance)
        {
            try
            {
                Create();
                ShopDefinitionSO shop = Array.Find(__instance.shops, s => s != null && s.shopId == Store);
                if (shop == null) return;
                shop.entries = shop.entries.Concat(All.Where(c => shop.FindEntry(c.Item) == null).Select(c => new ShopItemEntry
                {
                    item = c.Item, requiresIntroduction = false, quotaMode = ShopStockQuotaMode.自定量上限, customPoolPerRestock = 10, customVisibleCap = 10
                })).ToArray();
            }
            catch (Exception e) { Debug.LogError("[YuhanMod] 새 작물을 만들지 못함: " + e); }
        }

        /// <summary>가게는 게임 시간으로 한 시간마다 물건을 채운다. 처음부터 살 수 있게 몇 개 놓아 둔다.</summary>
        private static void ShopStartPostfix(ShopRuntime __instance)
        {
            foreach (Crop c in All) if (c.Item != null) __instance.StockAtLeast(Store, c.Item, 6);
        }

        private static void Create()
        {
            if (All[0].Item != null) return;
            ItemDefinitionSO seed = (ItemDefinitionSO)Potato.plantCrop;

            Texture2D sheet = Art.Picture("icons.png", false);
            const int cell = 256;
            Transform shelf = new GameObject("YuhanMod.Crops").transform; // 밭에 찍어 낼 원본을 두는 곳. 꺼 두어 보이지 않는다
            UnityEngine.Object.DontDestroyOnLoad(shelf.gameObject);
            shelf.gameObject.SetActive(false);

            for (int i = 0; i < All.Length; i++)
            {
                Crop c = All[i];
                Sprite icon = Sprite.Create(sheet, new Rect(i % 3 * cell, (1 - i / 3) * cell, cell, cell), new Vector2(0.5f, 0.5f), 100f, 0, SpriteMeshType.FullRect);
                icon.hideFlags = HideFlags.HideAndDontSave;

                c.Item = Clone(Potato, "YuhanMod_" + c.Model, c.Name, c.About, icon);
                c.Item.price = c.Price;
                c.Item.maxStack = c.Stack;
                c.Item.gridWidth = c.Item.gridHeight = c.Size;
                c.Item.cutSpriteHorizontal = icon;
                c.Item.ingredientCategoryId = c.Category;
                c.Item.satietyValue = c.Full * 2f; // 감자도 익히면 생으로 먹을 때의 두 배다
                c.Item.ingredientBuffs = new List<CookBuffValue> { new CookBuffValue(IngredientBuffType.胀气值, BuffValueMode.固定值, c.Gas) };

                c.Seed = Clone(seed, c.Item.name + "_seed", c.Name, c.About, icon);
                c.Seed.price = c.Price;
                c.Seed.naturalMatureSeconds = (long)c.Grow;
                c.Seed.yieldCountMin = c.Min;
                c.Seed.yieldCountMax = c.Max;
                c.Seed.yieldIngredient = c.Item;
                c.Seed.stages = new CropGrowthStageDef[ItemDefinitionSO.CropStageCount];
                for (int k = 0; k < c.Seed.stages.Length; k++)
                    c.Seed.stages[k] = new CropGrowthStageDef { stagePrefabs = new[] { Art.Make(c.Model + "_" + k, Art.Leaf, shelf) } };
                c.Item.plantCrop = c.Seed;

                ItemKeyRegistry.Register(c.Item);
                ItemKeyRegistry.Register(c.Seed);
            }
        }

        private static readonly System.Reflection.FieldInfo Guid = AccessTools.Field(typeof(ItemSO), "_locAssetGuid");

        /// <summary>게임의 물건을 베껴 새 물건을 만든다. 저장할 때는 name으로 구별하므로 한 번 정한 이름은 바꾸지 않는다.</summary>
        internal static ItemDefinitionSO Clone(ItemDefinitionSO from, string id, string name, string about, Sprite icon)
        {
            ItemDefinitionSO it = UnityEngine.Object.Instantiate(from);
            it.name = id;
            it.hideFlags = HideFlags.HideAndDontSave;
            Guid.SetValue(it, "");
            it.itemNameLoc = Text(name);
            it.descriptionLoc = Text(about);
            it.icon = it.equipSlotIcon = icon;
            return it;
        }

        internal static LocalizedString Text(string s) => new LocalizedString { zh = s, en = s, ja = s };

        // ── 몬스터가 지니고 다니는 것 ─────────────────────────
        /// <summary>그 이름의 새 작물. 없거나 새 작물을 꺼 두었으면 null이고, 감자로 친다.</summary>
        internal static Crop Named(string name) => Extras.NewCrops == 0f ? null : Array.Find(All, c => c.Name == name);

        /// <summary>땅에 떨어뜨린다. 싸우는 동안 사라지지 않게 게임의 전리품보다 오래(30초가 아니라 2분) 남긴다.</summary>
        internal static void Drop(ItemSO item, int amount, Vector3 at)
        {
            if (item != null && amount > 0) ItemWorldDropC.Spawn(item, amount, at, false, 0, null, 120f);
        }

        /// <summary>게임은 자기 잎 재질만 시든 색으로 바꾼다.</summary>
        private static void WitheredPostfix(Material src, Color tint, ref Material __result)
        {
            if (src != null && src == __result && src == Art.Leaf) __result = Art.Wither(tint);
        }
    }
}
