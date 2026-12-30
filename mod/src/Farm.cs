using System;
using System.Collections.Generic;
using System.Linq;
using Cooking;
using Cooking.Farming;
using HarmonyLib;
using UnityEngine;

namespace YuhanMod
{
    /// <summary>
    /// 작물을 쉽게 얻게 한다. 빨리 자라고 많이 나오며, E 한 번에 밭 전체를 거두고 다시 심는다.
    /// 심기와 수확은 모두 게임의 함수를 거치므로 저장, 퀘스트, 획득 기록은 원래대로 남는다.
    /// </summary>
    internal static class Farm
    {
        // 설정 (Mods/YuhanMod/Farm.ini)
        private static float _speed = 3f, _amount = 2f, _wholeField = 1f, _replant = 1f, _noWither = 1f, _showMessage = 1f;

        private static Action<FieldControllerC, int> _refreshPrompt;

        private static int _count; // 지금 거두는 칸에서 나올 개수
        private static bool _stored, _full;
        private static readonly Dictionary<string, int> Got = new Dictionary<string, int>();

        /// <summary>반짝이는 작물을 거뒀다.</summary>
        internal static event Action Shiny;

        public static void Install(Harmony h)
        {
            Ini ini = new Ini("Farm.ini");
            ini.Read("GrowSpeed", ref _speed, 100f);
            ini.Read("HarvestAmount", ref _amount, 20f);
            ini.Read("WholeField", ref _wholeField);
            ini.Read("Replant", ref _replant);
            ini.Read("NoWither", ref _noWither);
            ini.Read("ShowMessage", ref _showMessage);
            _speed = Mathf.Max(_speed, 0.1f);

            _refreshPrompt = AccessTools.MethodDelegate<Action<FieldControllerC, int>>(AccessTools.Method(typeof(FieldControllerC), "RefreshSlotActivator"));

            h.Patch(AccessTools.Method(typeof(CropSlotC), "Harvest"),
                prefix: new HarmonyMethod(typeof(Farm), nameof(HarvestPrefix)),
                finalizer: new HarmonyMethod(typeof(Farm), nameof(HarvestFinalizer)));
            h.Patch(AccessTools.Method(typeof(CropGrowthAccess), "RollHarvestCount"),
                prefix: new HarmonyMethod(typeof(Farm), nameof(CountPrefix)));
            h.Patch(AccessTools.Method(typeof(InventoryItemCounter), "TryConsumeOwned"),
                prefix: new HarmonyMethod(typeof(Farm), nameof(SeedPrefix)));
            h.Patch(AccessTools.Method(typeof(FieldControllerC), "TryInteractActiveSlot"),
                prefix: new HarmonyMethod(typeof(Farm), nameof(PressPrefix)),
                postfix: new HarmonyMethod(typeof(Farm), nameof(PressPostfix)));
            h.Patch(AccessTools.Method(typeof(FieldControllerC), "SyncAllSlotsFromTick"),
                postfix: new HarmonyMethod(typeof(Farm), nameof(SyncPostfix)));
            if (_speed != 1f)
                h.Patch(AccessTools.Method(typeof(ItemDefinitionSO), "GrowTotalSeconds"),
                    postfix: new HarmonyMethod(typeof(Farm), nameof(GrowPostfix)));
            if (_noWither != 0f)
                h.Patch(AccessTools.Method(typeof(CropSlotC), "AddFartExposure"),
                    prefix: new HarmonyMethod(typeof(Farm), nameof(Skip)));
        }

        // ── 빨리 자라기 ───────────────────────────────────────
        /// <summary>게임 시계는 그대로 두고 다 자라는 데 걸리는 시간만 줄인다. 비료로 빨라지는 것은 여기에 더해진다.</summary>
        private static void GrowPostfix(ref long __result) => __result = Math.Max(1L, (long)Math.Ceiling(__result / (double)_speed));

        private static bool Skip() => false;

        private static CropSlotC _near;
        private static CropSlotC.SlotState _nearState;

        /// <summary>칸 앞에 서 있는 동안 작물이 익으면 게임은 E 안내를 띄우지 않아 한 발 물러났다 와야 한다. 바뀐 때에 띄운다.</summary>
        private static void SyncPostfix(FieldControllerC __instance)
        {
            int at = __instance.CurrentSlotIndex;
            CropSlotC slot = __instance.GetSlot(at);
            if (slot == null) return;
            if (slot == _near && slot.state != _nearState && __instance.IsFieldInteractable()) _refreshPrompt(__instance, at);
            _near = slot;
            _nearState = slot.state;
        }

        // ── 많이 나오기 ───────────────────────────────────────
        /// <summary>
        /// 게임은 가방이 모자라면 넘치는 만큼 버린다. 전부 들어가는 쪽(가방, 창고)에 넣고,
        /// 둘 다 모자라면 거두지 않고 밭에 그대로 둔다.
        /// </summary>
        private static bool HarvestPrefix(CropSlotC __instance, ref bool __result, out IDisposable __state)
        {
            __state = null;
            ItemSO crop = __instance.planted;
            bool good = crop != null && __instance.state == CropSlotC.SlotState.可收获 && !__instance.IsWithered && !__instance.IsPolluted;
            ItemSO item = good ? CropGrowthAccess.YieldIngredient(crop) : null;
            if (item == null) return true; // 시든 작물 치우기 등은 게임이 하던 대로

            int n = Mathf.Max(1, Mathf.RoundToInt(CropGrowthAccess.RollHarvestCount(crop) * _amount));
            InventorySystem bag;
            PlayerRuntimeHub.TryGetInventory(out bag);
            if (Room(bag, item, __instance.IsShiny) < n)
            {
                if (Room(WarehouseSystem.Get(), item, __instance.IsShiny) < n)
                {
                    _full = true;
                    Say("가방도 창고도 꽉 찼어…");
                    __result = false;
                    return false;
                }
                _stored = true;
                __state = PlayerRuntimeHub.WarehouseFirst();
            }
            _count = n;

            string name = (__instance.IsShiny ? "반짝이 " : "") + item.GetLocalizedName();
            int had;
            Got.TryGetValue(name, out had);
            Got[name] = had + n;
            if (__instance.IsShiny) Shiny?.Invoke();
            return true;
        }

        private static void HarvestFinalizer(IDisposable __state)
        {
            _count = 0;
            __state?.Dispose();
        }

        private static bool CountPrefix(ref int __result)
        {
            if (_count == 0) return true;
            __result = _count;
            return false;
        }

        /// <summary>이 물건이 몇 개 더 들어가는지.</summary>
        internal static int Room(GridInventoryBehaviour grid, ItemSO item, bool shiny)
        {
            if (grid == null) return 0;
            int stack = item.isStackable ? item.maxStack : 1, room = 0, places = 0;
            GridPlacedItem probe = new GridPlacedItem { item = item, quantity = 1 };
            if (item.isStackable)
                foreach (GridPlacedItem p in grid.placedItems)
                    if (p.MatchesStack(item, shiny)) room += p.StackSpace;
            for (int y = 0; y < grid.GridRows; y++)
                for (int x = 0; x < grid.GridColumns; x++)
                    if (grid.CanPlaceFootprint(probe, x, y)) places++;
            // 여러 칸짜리 물건은 서로 겹치는 자리까지 세게 되므로, 그만큼 나눠서 적게 잡는다
            int overlap = (2 * probe.Width - 1) * (2 * probe.Height - 1);
            return room + (places + overlap - 1) / overlap * stack;
        }

        // ── E 한 번에 밭 전체 ─────────────────────────────────
        private static void PressPrefix(FieldControllerC __instance, out ItemSO __state)
        {
            CropSlotC slot = __instance.GetSlot(__instance.CurrentSlotIndex);
            __state = slot != null ? slot.planted : null;
            Got.Clear();
            _stored = _full = false;
        }

        /// <summary>E를 누른 칸에서 일어난 일(수확, 심기)을 그 밭의 나머지 칸에도 한다.</summary>
        private static void PressPostfix(FieldControllerC __instance, ItemSO __state)
        {
            FieldControllerC field = __instance;
            int at = field.CurrentSlotIndex;
            CropSlotC slot = field.GetSlot(at);
            if (slot == null) return;

            if (__state != null && slot.IsEmpty)
            {
                List<KeyValuePair<int, ItemSO>> empty = new List<KeyValuePair<int, ItemSO>> { new KeyValuePair<int, ItemSO>(at, __state) };
                if (_wholeField != 0f)
                    for (int i = 0; i < field.RootSlotCount; i++)
                    {
                        CropSlotC s = field.GetSlot(i);
                        ItemSO crop = s != null ? s.planted : null;
                        if (crop != null && field.TryHarvest(i)) empty.Add(new KeyValuePair<int, ItemSO>(i, crop));
                    }
                if (_replant != 0f)
                    foreach (KeyValuePair<int, ItemSO> e in empty)
                        field.TryPlantFromItem(e.Key, SeedOf(e.Value));
                if (Got.Count > 0)
                    Say(string.Join(", ", Got.Select(g => g.Key + " " + g.Value + "개")) + " 수확!"
                        + (_full ? "\n더는 넣을 곳이 없어…" : _stored ? "\n가방이 꽉 차서 창고에 넣었어" : ""));
            }
            else if (__state == null && !slot.IsEmpty && _wholeField != 0f)
            {
                for (int i = 0; i < field.RootSlotCount; i++)
                    if (field.CanPlantPendingAtSlot(i)) FieldPlantingIntent.TryPlantOnField(field, i);
            }
            else return;

            if (CropSlotGuiModule.Instance != null) CropSlotGuiModule.Instance.RefreshActiveField();
            _refreshPrompt(field, at);
        }

        /// <summary>이 작물을 심을 때 쓰는 물건. 감자처럼 수확물을 그대로 심는 작물은 수확물, 아니면 씨앗.</summary>
        private static ItemSO SeedOf(ItemSO crop)
        {
            ItemSO yield = CropGrowthAccess.YieldIngredient(crop), rules;
            int n;
            return CropPlantingBridge.TryResolve(yield, out rules, out n) && rules == crop ? yield : crop;
        }

        /// <summary>심을 때 게임은 맨 나중에 얻은 것부터 써서 방금 거둔 반짝이 작물이 먼저 사라진다. 보통 것부터 쓰게 한다.</summary>
        private static bool SeedPrefix(ItemSO item, int amount, ref bool __result)
        {
            foreach (GridInventoryBehaviour grid in new GridInventoryBehaviour[] { PlayerRuntimeHub.Inventory, WarehouseSystem.Get() })
            {
                GridPlacedItem p = grid != null ? grid.placedItems.FindLast(x => x.item == item && !x.闪光 && x.quantity >= amount) : null;
                if (p == null || !grid.TryConsumePlaced(p, amount)) continue;
                __result = true;
                return false;
            }
            return true;
        }

        private static void Say(string s)
        {
            if (_showMessage != 0f) HeadText.Show(s, 2.5f);
        }
    }
}
