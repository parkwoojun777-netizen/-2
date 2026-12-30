using System;
using System.Collections.Generic;
using System.Linq;
using Cooking;
using HarmonyLib;
using UnityEngine;

namespace YuhanMod
{
    /// <summary>
    /// 새 작물로 만드는 요리 아홉 가지. 게임의 으깬 감자와 그 요리법을 베껴 재료와 숫자만 바꾸므로
    /// 요리 화면, 썰기와 불 조절, 대성공, 저장은 게임이 하던 대로 처리한다.
    /// 효과와 포만감도 게임이 넣은 재료(Crops의 Cooked, Full)로 셈한다. 완성된 요리를 직접 고치면 게임이 조작으로 여긴다.
    /// </summary>
    internal static class Dishes
    {
        internal sealed class Dish
        {
            public string Id, Name, About;
            public readonly Dictionary<string, int> Need = new Dictionary<string, int>(); // 재료와 개수
            public int Bites, Cuts;             // 몇 입에 먹는지, 몇 번 써는지. 0이면 썰지 않는다
            public bool Cold;                   // 불에 올리지 않는다
            public float Seconds, Worth = 1.5f; // 한입의 효과가 이어지는 시간(초), 재료값의 몇 배로 팔리는지
            public int Luck = 200;              // 작을수록 대성공이 잘 난다. 으깬 감자가 200이고, 재료의 대성공 값은 모두 10이다
            public ItemDefinitionSO Item;
            public FoodBlueprintSO Recipe;
        }

        internal static readonly Dish[] All =
        {
            new Dish { Id = "grilledcorn", Name = "군옥수수", Need = { { "옥수수", 2 } }, Bites = 2, Seconds = 60, Worth = 1.4f, About = "노릇노릇하게 구워 버터를 올린 옥수수. 든든해서 한동안 힘이 세진다." },
            new Dish { Id = "carrotcake", Name = "당근 케이크", Need = { { "당근", 2 }, { "옥수수", 1 } }, Bites = 3, Cuts = 5, Seconds = 80, Worth = 1.8f, About = "당근을 듬뿍 넣어 구운 달콤한 케이크. 발걸음이 가벼워지고 힘도 난다." },
            new Dish { Id = "strawberrytart", Name = "딸기 타르트", Need = { { "딸기", 3 }, { "옥수수", 1 } }, Bites = 3, Cuts = 4, Seconds = 80, Worth = 1.8f, About = "바삭하게 구운 틀에 딸기를 가득 올렸다. 마력이 차오르고 힘도 난다." },
            new Dish { Id = "tomatostew", Name = "토마토 스튜", Need = { { "토마토", 2 }, { "당근", 1 }, { "감자", 1 } }, Bites = 3, Cuts = 6, Seconds = 80, Worth = 1.8f, About = "뭉근하게 끓인 새빨간 스튜. 체력이 차오르고 발걸음이 가벼워진다." },
            new Dish { Id = "cornsoup", Name = "옥수수 수프", Need = { { "옥수수", 2 }, { "감자", 1 } }, Bites = 3, Cuts = 4, Seconds = 100, About = "감자를 갈아 넣어 부드럽고 고소한 수프. 오래도록 힘이 난다." },
            new Dish { Id = "pumpkinporridge", Name = "호박죽", Need = { { "호박", 1 } }, Bites = 3, Cuts = 6, Seconds = 60, About = "새알심을 동동 띄운 달콤한 호박죽. 속이 든든해서 몸이 튼튼해진다." },
            new Dish { Id = "cabbageroll", Name = "양배추롤", Need = { { "양배추", 2 }, { "토마토", 1 } }, Bites = 3, Cuts = 5, Seconds = 80, Worth = 1.7f, About = "양배추로 돌돌 말아 토마토소스에 졸였다. 최대 체력이 늘고 체력이 차오른다." },
            new Dish { Id = "salad", Name = "채소 샐러드", Need = { { "양배추", 1 }, { "토마토", 1 }, { "당근", 1 } }, Bites = 2, Cuts = 7, Cold = true, Seconds = 80, About = "갓 딴 채소를 썰어 섞기만 하면 된다. 몸에 좋은 효과가 골고루 들어 있다." },
            new Dish { Id = "hotpot", Name = "풍년 전골", Need = { { "당근", 1 }, { "토마토", 1 }, { "옥수수", 1 }, { "호박", 1 }, { "양배추", 1 }, { "감자", 1 } }, Bites = 5, Cuts = 7, Seconds = 120, Worth = 2f, Luck = 10, About = "밭에서 난 것을 몽땅 넣고 끓인 전골. 대성공이 잘 나고 온갖 효과가 아주 오래 간다." },
        };

        private static readonly System.Reflection.FieldInfo Guid = AccessTools.Field(typeof(FoodBlueprintSO), "_locAssetGuid");

        public static void Install(Harmony h)
        {
            HarmonyMethod fill = new HarmonyMethod(typeof(Dishes), nameof(Fill));
            h.Patch(AccessTools.Method(typeof(FoodCraftGuiModule), "Awake"), postfix: fill);
            h.Patch(AccessTools.Method(typeof(FoodCraftGuiModule), nameof(FoodCraftGuiModule.Open)), prefix: fill);
        }

        /// <summary>요리 화면이 준비될 때와 열릴 때마다, 요리법 목록의 으깬 감자 뒤에 빠진 요리법을 잇는다.</summary>
        private static void Fill(FoodCraftGuiModule __instance)
        {
            try
            {
                Crops.Create();
                Create();
                __instance.blueprintCatalog.AddRange(All.Select(d => d.Recipe).Where(r => r != null && !__instance.blueprintCatalog.Contains(r)));
            }
            catch (Exception e) { Debug.LogError("[YuhanMod] 새 요리법을 넣지 못함: " + e); }
        }

        /// <summary>아직 없는 요리를 만든다. 하나가 잘못되어도 나머지는 만들고, 못 만든 것은 다음에 부를 때 다시 해 본다.</summary>
        internal static void Create()
        {
            if (All.All(d => d.Recipe != null)) return;
            ItemDefinitionSO mash = Array.Find(Resources.FindObjectsOfTypeAll<ItemDefinitionSO>(), i => i.name == "土豆泥");
            Texture2D sheet = Art.Picture("dishes.png", false);
            for (int i = 0; i < All.Length; i++)
            {
                if (All[i].Recipe != null) continue;
                try { Make(All[i], mash, Art.Icon(sheet, i)); }
                catch (Exception e) { Debug.LogError("[YuhanMod] " + All[i].Name + "을(를) 만들지 못함: " + e); }
            }
        }

        private static void Make(Dish d, ItemDefinitionSO mash, Sprite icon)
        {
            List<CookIngredientStack> usual = d.Need.Select(n => CookItemAccess.ToCookStack(n.Key == "감자" ? Crops.Potato : Crops.Named(n.Key).Item, n.Value)).ToList();

            FoodBlueprintSO r = UnityEngine.Object.Instantiate(mash.sourceBlueprint);
            r.name = "YuhanMod_" + d.Id + "_recipe";
            r.hideFlags = HideFlags.HideAndDontSave;
            Guid.SetValue(r, "");
            r.blueprintNameLoc = Crops.Text(d.Name);
            r.blueprintDescLoc = Crops.Text(d.About);
            r.icon = icon;
            r.parameters.baseBites = d.Bites;
            r.parameters.greatSuccessThreshold = d.Luck;
            r.parameters.categoryReqs = usual.Select(s => new CookCategoryReq { categoryId = s.category, requiredPortions = s.count, maxDistinctTypes = 2 }).ToList(); // 보통 것과 반짝이는 것
            r.buffDurationSeconds = d.Seconds;
            r.priceIntegral = d.Worth;
            // 베낀 순서는 썰기, 불 조절이다
            if (d.Cold) r.craftSteps.RemoveAt(1);
            if (d.Cuts == 0) r.craftSteps.RemoveAt(0);
            else r.craftSteps[0].baseCount = d.Cuts;

            // 만들어 먹을 때는 넣은 재료로 셈하고, 물건 자체에는 딱 맞게 넣은 보통 결과를 적어 둔다
            CookResult plain = CookingService.Preview(r, usual, null).result;
            ItemDefinitionSO it = Crops.Clone(mash, "YuhanMod_" + d.Id, d.Name, d.About, icon);
            it.price = Mathf.RoundToInt(r.UnitPriceFor(CookingService.IngredientCost(r.parameters, usual)));
            it.foodBaseBuffs = plain.buffs.Select(b => new CookBuffValue(b.buffType, b.mode, b.baseValue)).ToList();
            it.fallbackSatietyPerBite = CookingFormula.SatietyPerBite(plain.totalSatiety, plain.bites);
            it.sourceBlueprint = r;
            r.output = it;
            ItemKeyRegistry.Register(it);
            d.Item = it;
            d.Recipe = r;
        }
    }
}
