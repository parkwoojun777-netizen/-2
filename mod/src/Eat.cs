using System;
using System.Collections.Generic;
using System.Linq;
using Cooking;
using HarmonyLib;
using TMPro;
using UnityEngine;
using UnityEngine.UI;

namespace YuhanMod
{
    /// <summary>
    /// 감자와 새 작물을 요리하지 않고 그냥 먹는다. 가방에서 오른쪽 클릭했을 때 나오는 메뉴에 "먹기"를 더한다.
    /// 먹는 동작과 포만감, 가스 계산은 게임의 음식과 똑같이 처리된다.
    /// </summary>
    internal static class Eat
    {
        /// <summary>작물마다 하나씩, 그것을 생으로 먹었을 때의 음식.</summary>
        private static readonly Dictionary<ItemSO, ItemDefinitionSO> Raw = new Dictionary<ItemSO, ItemDefinitionSO>();

        private static RectTransform _button;
        private static GridPlacedItem _placed;
        private static GridInventoryBehaviour _bag;
        private static ItemUseContextPanel _panel;

        public static void Install(Harmony h)
        {
            h.Patch(AccessTools.Method(typeof(ItemUseContextPanel), "RefreshUsePanelContent"), postfix: new HarmonyMethod(typeof(Eat), nameof(MenuPostfix)));
            h.Patch(AccessTools.Method(typeof(ItemUseContextPanel), "ContainsScreenPoint"), postfix: new HarmonyMethod(typeof(Eat), nameof(HitPostfix)));
        }

        /// <summary>생으로 먹을 수 있는 것이면 그 음식, 아니면 null.</summary>
        public static ItemDefinitionSO FoodOf(ItemSO item)
        {
            ItemDefinitionSO food, def = item as ItemDefinitionSO;
            if (def == null || Raw.TryGetValue(item, out food)) return def == null ? null : Raw[item];
            Crops.Crop c = Array.Find(Crops.All, x => x.Item == item);
            food = c != null ? Make(def, c.Full, c.Gas, c.Urge, c) : def.name == "马铃薯" ? Make(def, 10f, 20f, 5f, null) : null;
            return Raw[item] = food;
        }

        private static ItemDefinitionSO Make(ItemDefinitionSO def, float full, float gas, float urge, Crops.Crop c)
        {
            ItemDefinitionSO f = Crops.Clone(def, def.name + "_raw", def.GetLocalizedName(), "", def.icon);
            f.kind = ItemDefinitionKind.成品食物;
            f.canPlantAsSeed = false;
            f.fallbackSatietyPerBite = full;
            f.baseGasPerBite = gas;
            f.baseUrgePerBite = urge;
            f.foodBaseBuffs = new List<CookBuffValue>();
            if (c != null && c.Value > 0f)
            {
                f.foodBaseBuffs.Add(new CookBuffValue(c.Buff, c.Mode, c.Value));
                f.buffDuration = c.Seconds;
            }
            return f;
        }

        public static bool TryEat(GridPlacedItem placed, GridInventoryBehaviour bag)
        {
            GameObject player = PlayerRuntimeHub.Player;
            if (placed == null || bag == null || player == null || !bag.placedItems.Contains(placed)) return false;
            ItemSO item = placed.item;
            ItemDefinitionSO food = FoodOf(item);
            // 이야기에 필요해서 남겨 둬야 하는 물건이면 게임의 "사용"처럼 막는다
            if (food == null || ItemUseLock.SelfBlocked(item) || !ItemQuestRule.MayUse(item)) return false;
            float full = food.fallbackSatietyPerBite;
            if (placed.闪光) food.fallbackSatietyPerBite = full * (1f + ItemDefinitionSO.闪光加成); // 반짝이는 것은 요리할 때처럼 더 배부르다
            food.Use(player, player, null);
            food.fallbackSatietyPerBite = full;
            ItemUseLock.NoteSelfUse(item);
            bag.TryConsumePlaced(placed);
            Eaten?.Invoke(item);
            return true;
        }

        public static event Action<ItemSO> Eaten;

        // ── 오른쪽 클릭 메뉴 ──────────────────────────────────
        private static void MenuPostfix(ItemUseContextPanel __instance, GameObject ___usePanelRoot, Button ___cancelButton, GridPlacedItem ____placed, GridInventoryBehaviour ____inventory)
        {
            _panel = __instance;
            _placed = ____placed;
            _bag = ____inventory;
            bool can = ____placed != null && FoodOf(____placed.item) != null && ___usePanelRoot != null && ___cancelButton != null;
            if (can && (_button == null || _button.parent != ___usePanelRoot.transform)) Build(___usePanelRoot.transform, ___cancelButton);
            if (_button != null) _button.gameObject.SetActive(can);
            if (can) _button.GetComponent<Button>().interactable = !ItemUseLock.SelfBlocked(____placed.item) && ItemQuestRule.MayUse(____placed.item);
        }

        private static void Build(Transform panel, Button like)
        {
            if (_button != null) UnityEngine.Object.Destroy(_button.gameObject);
            Button b = UnityEngine.Object.Instantiate(like, panel, false);
            b.name = "YuhanMod.Eat";
            b.onClick = new Button.ButtonClickedEvent();
            b.onClick.AddListener(Click);
            // 다른 단추들의 자리는 그대로 두고 그 바로 아래에 붙인다
            LayoutElement free = b.GetComponent<LayoutElement>();
            if (free == null) free = b.gameObject.AddComponent<LayoutElement>();
            free.ignoreLayout = true;
            b.GetComponentInChildren<TMP_Text>(true).text = "먹기";
            b.gameObject.AddComponent<Below>();
            _button = (RectTransform)b.transform;
        }

        private static void Click()
        {
            if (!TryEat(_placed, _bag)) return;
            _panel.Hide();
            if (InventoryWindowManager.Instance != null) InventoryWindowManager.Instance.RefreshUI();
        }

        /// <summary>게임은 마우스가 메뉴를 벗어나면 메뉴를 닫는다. "먹기" 위도 메뉴 안으로 친다.</summary>
        private static void HitPostfix(Vector2 screenPoint, ref bool __result)
        {
            if (__result || _button == null || !_button.gameObject.activeInHierarchy) return;
            Canvas canvas = _button.GetComponentInParent<Canvas>();
            Camera cam = canvas != null && canvas.renderMode == RenderMode.ScreenSpaceCamera ? canvas.worldCamera : null;
            __result = RectTransformUtility.RectangleContainsScreenPoint(_button, screenPoint, cam);
        }

        /// <summary>보이는 단추 가운데 가장 아래 것과 같은 크기로 그 밑에 놓는다.</summary>
        private sealed class Below : MonoBehaviour
        {
            private void LateUpdate()
            {
                RectTransform me = (RectTransform)transform, panel = (RectTransform)me.parent;
                Vector3[] c = new Vector3[4];
                RectTransform low = null;
                float y = 0f;
                foreach (Button b in panel.GetComponentsInChildren<Button>(false))
                {
                    if (b.transform == me) continue;
                    ((RectTransform)b.transform).GetWorldCorners(c);
                    if (low == null || c[0].y < y) { low = (RectTransform)b.transform; y = c[0].y; }
                }
                if (low == null) return;
                low.GetWorldCorners(c);
                Vector3 lo = panel.InverseTransformPoint(c[0]), hi = panel.InverseTransformPoint(c[2]);
                me.anchorMin = me.anchorMax = panel.pivot;
                me.pivot = new Vector2(0.5f, 1f);
                me.sizeDelta = new Vector2(hi.x - lo.x, hi.y - lo.y);
                me.anchoredPosition = new Vector2((lo.x + hi.x) / 2f, lo.y - Mathf.Max(2f, (hi.y - lo.y) * 0.08f));
            }
        }
    }
}
