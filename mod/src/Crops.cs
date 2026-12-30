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
            public string Name, Model, About;
            public int Price, Stack = 8, Size = 1, Min, Max;
            public float Grow;                 // 다 자라는 시간(초). Farm.ini의 GrowSpeed로 더 빨라진다
            public float Full, Gas, Urge;      // 생으로 먹을 때 포만감, 가스, 배설 욕구
            public IngredientBuffType Buff;    // 먹으면 붙는 효과
            public BuffValueMode Mode;
            public float Value, Seconds;       // 생으로 먹을 때의 세기와 시간
            public float Cooked;               // 요리에 넣을 때의 세기. 여러 재료를 섞으면 게임이 평균을 낸다
            public ItemDefinitionSO Item, Seed;
        }

        internal static readonly Crop[] All =
        {
            new Crop { Name = "당근", Model = "carrot", Price = 4, Grow = 480, Min = 4, Max = 6, Full = 8, Gas = 4, Urge = 3, Buff = IngredientBuffType.移动速度, Mode = BuffValueMode.百分比, Value = 8, Seconds = 60, Cooked = 15, About = "아삭아삭하고 달콤하다. 먹으면 한동안 발걸음이 가벼워진다. 요리에 넣으면 더 좋다." },
            new Crop { Name = "토마토", Model = "tomato", Price = 4, Grow = 720, Min = 5, Max = 8, Full = 7, Gas = 2, Urge = 4, Buff = IngredientBuffType.生命回复, Value = 1, Seconds = 20, Cooked = 3, About = "햇볕을 듬뿍 받아 새빨갛다. 먹으면 체력이 조금씩 차오른다. 요리에 넣으면 더 좋다." },
            new Crop { Name = "딸기", Model = "strawberry", Price = 3, Grow = 540, Min = 6, Max = 9, Full = 5, Gas = 1, Urge = 2, Buff = IngredientBuffType.魔力回复, Value = 1, Seconds = 20, Cooked = 3, About = "한입에 쏙 들어가는 새콤달콤한 딸기. 먹으면 마력이 조금씩 차오른다. 요리에 넣으면 더 좋다." },
            new Crop { Name = "옥수수", Model = "corn", Price = 8, Grow = 900, Min = 3, Max = 5, Full = 14, Gas = 12, Urge = 6, Buff = IngredientBuffType.力量, Value = 2, Seconds = 60, Cooked = 6, About = "알이 꽉 찬 옥수수. 먹으면 든든해서 한동안 힘이 세진다. 요리에 넣으면 더 좋다." },
            new Crop { Name = "호박", Model = "pumpkin", Price = 20, Stack = 4, Size = 2, Grow = 1200, Min = 2, Max = 3, Full = 30, Gas = 10, Urge = 8, Buff = IngredientBuffType.防御力, Value = 3, Seconds = 60, Cooked = 6, About = "묵직하고 큼직한 호박. 먹으면 배가 아주 부르고 한동안 몸이 튼튼해진다. 요리에 넣으면 더 좋다." },
            new Crop { Name = "양배추", Model = "cabbage", Price = 7, Grow = 600, Min = 3, Max = 4, Full = 9, Gas = 40, Urge = 10, Buff = IngredientBuffType.最大生命, Cooked = 30, About = "겹겹이 꽉 찬 양배추. 그냥 먹으면 뱃속에 가스가 금방 찬다. 요리에 넣으면 한동안 최대 체력이 늘어난다." },
        };

        private const string Store = "杂货铺", Tavern = "tavern"; // 마을 잡화점, 요리를 사 주는 술집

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
                Trade(__instance, Store, All.Select(c => new ShopItemEntry
                {
                    item = c.Item, requiresIntroduction = false, quotaMode = ShopStockQuotaMode.自定量上限, customPoolPerRestock = 10, customVisibleCap = 10
                }));
                Dishes.Create();
                // 술집은 으깬 감자처럼 사 주기만 한다
                Trade(__instance, Tavern, Dishes.All.Where(d => d.Item != null).Select(d => new ShopItemEntry { item = d.Item, playerCanBuy = false, requiresIntroduction = false, sellToGhostRatio = 0f }));
            }
            catch (Exception e) { Debug.LogError("[YuhanMod] 새 작물과 요리를 만들지 못함: " + e); }
        }

        private static void Trade(ShopRuntime shops, string id, IEnumerable<ShopItemEntry> more)
        {
            ShopDefinitionSO shop = Array.Find(shops.shops, s => s != null && s.shopId == id);
            if (shop != null) shop.entries = shop.entries.Concat(more.Where(e => shop.FindEntry(e.item) == null)).ToArray();
        }

        /// <summary>가게는 게임 시간으로 한 시간마다 물건을 채운다. 처음부터 살 수 있게 몇 개 놓아 둔다.</summary>
        private static void ShopStartPostfix(ShopRuntime __instance)
        {
            foreach (Crop c in All) if (c.Item != null) __instance.StockAtLeast(Store, c.Item, 6);
        }

        internal static void Create()
        {
            if (All[0].Item != null) return;
            ItemDefinitionSO seed = (ItemDefinitionSO)Potato.plantCrop;

            Texture2D sheet = Art.Picture("icons.png", false);
            Transform shelf = new GameObject("YuhanMod.Crops").transform; // 밭에 찍어 낼 원본을 두는 곳. 꺼 두어 보이지 않는다
            UnityEngine.Object.DontDestroyOnLoad(shelf.gameObject);
            shelf.gameObject.SetActive(false);

            for (int i = 0; i < All.Length; i++)
            {
                Crop c = All[i];
                Sprite icon = Art.Icon(sheet, i);

                c.Item = Clone(Potato, "YuhanMod_" + c.Model, c.Name, c.About, icon);
                c.Item.price = c.Price;
                c.Item.maxStack = c.Stack;
                c.Item.gridWidth = c.Item.gridHeight = c.Size;
                c.Item.cutSpriteHorizontal = icon;
                c.Item.ingredientCategoryId = c.Name; // 요리법이 "뿌리채소"가 아니라 "당근"을 찾게 한다. 게임의 재료 갈래에 없는 이름은 그대로 화면에 나온다
                c.Item.satietyValue = c.Full * 2f; // 감자도 익히면 생으로 먹을 때의 두 배다
                c.Item.ingredientBuffs = new List<CookBuffValue> { new CookBuffValue(IngredientBuffType.胀气值, BuffValueMode.固定值, c.Gas), new CookBuffValue(c.Buff, c.Mode, c.Cooked) };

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
