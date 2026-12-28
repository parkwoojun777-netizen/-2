/*
 * The Windows classes Windows.UI.ViewManagement.UISettings and AccessibilitySettings. Wine 10.10 has most methods of the
 * first one only as stubs that return E_NOTIMPL, and it does not have the second one. C++/WinRT turns every error into an
 * exception that programs do not expect here, so for example games with the App UI package of Unity crash while they load.
 *
 * The settings do not change as long as a game runs, so the handlers for changes are never called.
 *
 * Based on dlls/windows.ui of Wine 12.0-rc3:
 * Copyright (C) 2023 Mohamad Al-Jaf
 * Copyright 2025 Zhiyi Zhang for CodeWeavers
 *
 * This library is free software; you can redistribute it and/or modify it under the terms of the GNU Lesser General Public
 * License as published by the Free Software Foundation; either version 2.1 of the License, or (at your option) any later
 * version.
 *
 * This library is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty
 * of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU Lesser General Public License for more details.
 */
#define COBJMACROS
#define INITGUID
#include <windows.h>
#include <activation.h>
#include <winstring.h>

#define COUNT(array) (sizeof(array) / sizeof(*(array)))
#define MAX_INTERFACES 6

DEFINE_GUID(IID_IUISettings, 0x85361600, 0x1c63, 0x4627, 0xbc, 0xb1, 0x3a, 0x89, 0xe0, 0xbc, 0x9c, 0x55);
DEFINE_GUID(IID_IUISettings2, 0xbad82401, 0x2721, 0x44f9, 0xbb, 0x91, 0x2b, 0xb2, 0x28, 0xbe, 0x44, 0x2f);
DEFINE_GUID(IID_IUISettings3, 0x03021be4, 0x5254, 0x4781, 0x81, 0x94, 0x51, 0x68, 0xf7, 0xd0, 0x6d, 0x7b);
DEFINE_GUID(IID_IUISettings4, 0x52bb3002, 0x919b, 0x4d6b, 0x9b, 0x78, 0x8d, 0xd6, 0x6f, 0xf4, 0xb9, 0x3b);
DEFINE_GUID(IID_IUISettings5, 0x5349d588, 0x0cb5, 0x5f05, 0xbd, 0x34, 0x70, 0x6b, 0x32, 0x31, 0xf0, 0xbd);
DEFINE_GUID(IID_IUISettings6, 0xaef19bd7, 0xfe31, 0x5a04, 0xad, 0xa4, 0x46, 0x9a, 0xae, 0xc6, 0xdf, 0xa9);
DEFINE_GUID(IID_IAccessibilitySettings, 0xfe0e8147, 0xc4c0, 0x4562, 0xb9, 0x62, 0x13, 0x27, 0xb5, 0x2a, 0xd5, 0xb9);
/* Not in every version of the headers. */
DEFINE_GUID(IID_AgileObject, 0x94ea2b94, 0xe9cc, 0x49e0, 0xc0, 0xff, 0xee, 0x64, 0xca, 0x8f, 0x5b, 0x90);
DEFINE_GUID(IID_WeakReference, 0x00000037, 0, 0, 0xc0, 0, 0, 0, 0, 0, 0, 0x46);
DEFINE_GUID(IID_WeakReferenceSource, 0x00000038, 0, 0, 0xc0, 0, 0, 0, 0, 0, 0, 0x46);

struct color { BYTE a, r, g, b; };
struct size { FLOAT width, height; };

/* What the pointer to an interface points to. */
struct com_interface {
    const void *const *methods;
    struct object *object;
};

struct class {
    const WCHAR *name;
    ULONG count;
    const IID *ids[MAX_INTERFACES];
    const void *const *methods[MAX_INTERFACES];
};

struct object {
    const struct class *class;
    LONG strong_references;
    /* All strong references together count as one. */
    LONG weak_references;
    struct com_interface weak_reference_source;
    struct com_interface weak_reference;
    struct com_interface interfaces[MAX_INTERFACES];
};

/* Methods that all interfaces have */

static HRESULT WINAPI object_QueryInterface(struct com_interface *iface, REFIID iid, void **out) {
    struct object *object = iface->object;
    struct com_interface *result = NULL;

    if (!out) return E_POINTER;
    if (IsEqualGUID(iid, &IID_IUnknown) || IsEqualGUID(iid, &IID_IInspectable) || IsEqualGUID(iid, &IID_AgileObject)) {
        result = object->interfaces;
    }
    else if (IsEqualGUID(iid, &IID_WeakReferenceSource)) result = &object->weak_reference_source;
    for (ULONG i = 0; i < object->class->count && !result; i++) {
        if (IsEqualGUID(iid, object->class->ids[i])) result = &object->interfaces[i];
    }

    *out = result;
    if (!result) return E_NOINTERFACE;
    InterlockedIncrement(&object->strong_references);
    return S_OK;
}

static ULONG WINAPI object_AddRef(struct com_interface *iface) {
    return InterlockedIncrement(&iface->object->strong_references);
}

static ULONG WINAPI weak_reference_Release(struct com_interface *iface) {
    struct object *object = iface->object;
    ULONG references = InterlockedDecrement(&object->weak_references);
    if (!references) HeapFree(GetProcessHeap(), 0, object);
    return references;
}

static ULONG WINAPI object_Release(struct com_interface *iface) {
    ULONG references = InterlockedDecrement(&iface->object->strong_references);
    if (!references) weak_reference_Release(&iface->object->weak_reference);
    return references;
}

static HRESULT WINAPI object_GetIids(struct com_interface *iface, ULONG *count, IID **iids) {
    const struct class *class = iface->object->class;
    *count = 0;
    if (!(*iids = CoTaskMemAlloc(class->count * sizeof(IID)))) return E_OUTOFMEMORY;
    for (; *count < class->count; ++*count) (*iids)[*count] = *class->ids[*count];
    return S_OK;
}

static HRESULT WINAPI object_GetRuntimeClassName(struct com_interface *iface, HSTRING *name) {
    return WindowsCreateString(iface->object->class->name, lstrlenW(iface->object->class->name), name);
}

static HRESULT WINAPI object_GetTrustLevel(struct com_interface *iface, TrustLevel *level) {
    *level = BaseTrust;
    return S_OK;
}

#define UNKNOWN_METHODS object_QueryInterface, object_AddRef, object_Release
#define INSPECTABLE_METHODS UNKNOWN_METHODS, object_GetIids, object_GetRuntimeClassName, object_GetTrustLevel

/* All events */

static HRESULT WINAPI add_handler(struct com_interface *iface, IUnknown *handler, INT64 *token) {
    static LONG last_token;
    *token = InterlockedIncrement(&last_token);
    return S_OK;
}

static HRESULT WINAPI remove_handler(struct com_interface *iface, INT64 token) {
    return S_OK;
}

/* IWeakReferenceSource and IWeakReference */

static HRESULT WINAPI weak_reference_source_GetWeakReference(struct com_interface *iface, struct com_interface **out) {
    InterlockedIncrement(&iface->object->weak_references);
    *out = &iface->object->weak_reference;
    return S_OK;
}

static HRESULT WINAPI weak_reference_QueryInterface(struct com_interface *iface, REFIID iid, void **out) {
    if (!out) return E_POINTER;
    *out = IsEqualGUID(iid, &IID_IUnknown) || IsEqualGUID(iid, &IID_WeakReference) ? iface : NULL;
    if (!*out) return E_NOINTERFACE;
    InterlockedIncrement(&iface->object->weak_references);
    return S_OK;
}

static ULONG WINAPI weak_reference_AddRef(struct com_interface *iface) {
    return InterlockedIncrement(&iface->object->weak_references);
}

static HRESULT WINAPI weak_reference_Resolve(struct com_interface *iface, REFIID iid, void **out) {
    struct object *object = iface->object;
    LONG references = object->strong_references, previous;

    *out = NULL;
    do {
        /* This is how the caller gets to know that the object does not exist any more. */
        if (!references) return S_OK;
        previous = references;
        references = InterlockedCompareExchange(&object->strong_references, previous + 1, previous);
    } while (references != previous);

    HRESULT result = object_QueryInterface(object->interfaces, iid, out);
    object_Release(object->interfaces);
    return result;
}

static const void *const weak_reference_source_methods[] = {UNKNOWN_METHODS, weak_reference_source_GetWeakReference};
static const void *const weak_reference_methods[] = {
    weak_reference_QueryInterface, weak_reference_AddRef, weak_reference_Release, weak_reference_Resolve
};

/* Settings */

static UINT get_parameter(UINT action, UINT default_value) {
    UINT value = default_value;
    return SystemParametersInfoW(action, 0, &value, 0) ? value : default_value;
}

static UINT get_user_setting(const WCHAR *key, const WCHAR *name, UINT default_value) {
    DWORD value, size = sizeof(value);
    return RegGetValueW(HKEY_CURRENT_USER, key, name, RRF_RT_REG_DWORD, NULL, &value, &size) ? default_value : value;
}

static HRESULT get_metrics(int width, int height, struct size *value) {
    value->width = GetSystemMetrics(width);
    value->height = GetSystemMetrics(height);
    return S_OK;
}

static void set_color(struct color *color, COLORREF value) {
    *color = (struct color){255, GetRValue(value), GetGValue(value), GetBValue(value)};
}

/* IUISettings */

static HRESULT WINAPI get_HandPreference(struct com_interface *iface, int *value) {
    *value = 1; /* right-handed */
    return S_OK;
}

static HRESULT WINAPI get_CursorSize(struct com_interface *iface, struct size *value) {
    return get_metrics(SM_CXCURSOR, SM_CYCURSOR, value);
}

static HRESULT WINAPI get_ScrollBarSize(struct com_interface *iface, struct size *value) {
    return get_metrics(SM_CXVSCROLL, SM_CYHSCROLL, value);
}

static HRESULT WINAPI get_ScrollBarArrowSize(struct com_interface *iface, struct size *value) {
    return get_metrics(SM_CXHSCROLL, SM_CYVSCROLL, value);
}

static HRESULT WINAPI get_ScrollBarThumbBoxSize(struct com_interface *iface, struct size *value) {
    return get_metrics(SM_CXHTHUMB, SM_CYVTHUMB, value);
}

static HRESULT WINAPI get_MessageDuration(struct com_interface *iface, UINT32 *value) {
    *value = get_parameter(SPI_GETMESSAGEDURATION, 5);
    return S_OK;
}

static HRESULT WINAPI get_AnimationsEnabled(struct com_interface *iface, BYTE *value) {
    *value = get_parameter(SPI_GETCLIENTAREAANIMATION, TRUE) != 0;
    return S_OK;
}

static HRESULT WINAPI get_CaretBrowsingEnabled(struct com_interface *iface, BYTE *value) {
    *value = FALSE;
    return S_OK;
}

static HRESULT WINAPI get_CaretBlinkRate(struct com_interface *iface, UINT32 *value) {
    *value = GetCaretBlinkTime();
    return S_OK;
}

static HRESULT WINAPI get_CaretWidth(struct com_interface *iface, UINT32 *value) {
    *value = get_parameter(SPI_GETCARETWIDTH, 1);
    return S_OK;
}

static HRESULT WINAPI get_DoubleClickTime(struct com_interface *iface, UINT32 *value) {
    *value = GetDoubleClickTime();
    return S_OK;
}

static HRESULT WINAPI get_MouseHoverTime(struct com_interface *iface, UINT32 *value) {
    *value = get_parameter(SPI_GETMOUSEHOVERTIME, 400);
    return S_OK;
}

static HRESULT WINAPI UIElementColor(struct com_interface *iface, UINT element, struct color *value) {
    /* In the order of UIElementType. All others are only for phones. */
    static const BYTE colors[] = {
        COLOR_ACTIVECAPTION, COLOR_BACKGROUND, COLOR_BTNFACE, COLOR_BTNTEXT, COLOR_CAPTIONTEXT, COLOR_GRAYTEXT, COLOR_HIGHLIGHT,
        COLOR_HIGHLIGHTTEXT, COLOR_HOTLIGHT, COLOR_INACTIVECAPTION, COLOR_INACTIVECAPTIONTEXT, COLOR_WINDOW, COLOR_WINDOWTEXT
    };

    if (element < COUNT(colors)) {
        set_color(value, GetSysColor(colors[element]));
    }
    else *value = (struct color){0, 0, 0, 0};
    return S_OK;
}

static const void *const settings_methods[] = {
    INSPECTABLE_METHODS, get_HandPreference, get_CursorSize, get_ScrollBarSize, get_ScrollBarArrowSize, get_ScrollBarThumbBoxSize,
    get_MessageDuration, get_AnimationsEnabled, get_CaretBrowsingEnabled, get_CaretBlinkRate, get_CaretWidth, get_DoubleClickTime,
    get_MouseHoverTime, UIElementColor
};

/* IUISettings2 */

static HRESULT WINAPI get_TextScaleFactor(struct com_interface *iface, DOUBLE *value) {
    *value = get_user_setting(L"Software\\Microsoft\\Accessibility", L"TextScaleFactor", 100) / 100.0;
    if (*value < 1.0 || *value > 2.25) *value = 1.0;
    return S_OK;
}

static const void *const settings2_methods[] = {INSPECTABLE_METHODS, get_TextScaleFactor, add_handler, remove_handler};

/* IUISettings3 */

static HRESULT WINAPI GetColorValue(struct com_interface *iface, UINT type, struct color *value) {
    /* The default accent colors of Windows, from the lightest to the darkest. */
    DWORD palette[8] = {0xffd8a6, 0xedb976, 0xe39c42, 0xd77800, 0x9e5a00, 0x754200, 0x422600}, size = sizeof(palette);
    BOOL light = get_user_setting(L"Software\\Microsoft\\Windows\\CurrentVersion\\Themes\\Personalize", L"AppsUseLightTheme", TRUE);

    switch (type) {
        case 0: /* background */
            set_color(value, light ? 0xffffff : 0);
            break;
        case 1: /* foreground */
            set_color(value, light ? 0 : 0xffffff);
            break;
        case 2: case 3: case 4: case 5: case 6: case 7: case 8: /* from AccentDark3 over Accent to AccentLight3 */
            RegGetValueW(HKEY_CURRENT_USER, L"Software\\Microsoft\\Windows\\CurrentVersion\\Explorer\\Accent", L"AccentPalette",
                RRF_RT_REG_BINARY, NULL, palette, &size);
            set_color(value, palette[8 - type]);
            break;
        default:
            set_color(value, palette[3]);
            break;
    }
    return S_OK;
}

static const void *const settings3_methods[] = {INSPECTABLE_METHODS, GetColorValue, add_handler, remove_handler};

/* IUISettings4, 5 and 6 */

static HRESULT WINAPI get_AdvancedEffectsEnabled(struct com_interface *iface, BYTE *value) {
    *value = TRUE;
    return S_OK;
}

static HRESULT WINAPI get_AutoHideScrollBars(struct com_interface *iface, BYTE *value) {
    *value = FALSE;
    return S_OK;
}

static const void *const settings4_methods[] = {INSPECTABLE_METHODS, get_AdvancedEffectsEnabled, add_handler, remove_handler};
static const void *const settings5_methods[] = {INSPECTABLE_METHODS, get_AutoHideScrollBars, add_handler, remove_handler};
static const void *const settings6_methods[] = {INSPECTABLE_METHODS, add_handler, remove_handler, add_handler, remove_handler};

/* IAccessibilitySettings */

static HRESULT WINAPI get_HighContrast(struct com_interface *iface, BYTE *value) {
    HIGHCONTRASTW contrast = {.cbSize = sizeof(contrast)};
    *value = SystemParametersInfoW(SPI_GETHIGHCONTRAST, sizeof(contrast), &contrast, 0) && (contrast.dwFlags & HCF_HIGHCONTRASTON);
    return S_OK;
}

static HRESULT WINAPI get_HighContrastScheme(struct com_interface *iface, HSTRING *value) {
    /* An empty string */
    *value = NULL;
    return S_OK;
}

static const void *const accessibility_settings_methods[] = {
    INSPECTABLE_METHODS, get_HighContrast, get_HighContrastScheme, add_handler, remove_handler
};

/* IActivationFactory */

struct factory {
    const void *const *methods;
    struct class class;
};

static HRESULT WINAPI factory_QueryInterface(struct factory *factory, REFIID iid, void **out) {
    if (!out) return E_POINTER;
    BOOL known = IsEqualGUID(iid, &IID_IUnknown) || IsEqualGUID(iid, &IID_IInspectable) || IsEqualGUID(iid, &IID_IActivationFactory);
    *out = known ? factory : NULL;
    return known ? S_OK : E_NOINTERFACE;
}

/* The factories exist as long as this library. */
static ULONG WINAPI factory_AddRef(struct factory *factory) {
    return 2;
}

static ULONG WINAPI factory_Release(struct factory *factory) {
    return 1;
}

static HRESULT WINAPI factory_GetIids(struct factory *factory, ULONG *count, IID **iids) {
    *count = 0;
    *iids = NULL;
    return S_OK;
}

static HRESULT WINAPI factory_GetRuntimeClassName(struct factory *factory, HSTRING *name) {
    return WindowsCreateString(factory->class.name, lstrlenW(factory->class.name), name);
}

static HRESULT WINAPI factory_GetTrustLevel(struct factory *factory, TrustLevel *level) {
    *level = BaseTrust;
    return S_OK;
}

static HRESULT WINAPI factory_ActivateInstance(struct factory *factory, struct com_interface **instance) {
    struct object *object = HeapAlloc(GetProcessHeap(), HEAP_ZERO_MEMORY, sizeof(*object));
    *instance = NULL;
    if (!object) return E_OUTOFMEMORY;

    object->class = &factory->class;
    object->strong_references = object->weak_references = 1;
    object->weak_reference_source = (struct com_interface){weak_reference_source_methods, object};
    object->weak_reference = (struct com_interface){weak_reference_methods, object};
    for (ULONG i = 0; i < factory->class.count; i++) object->interfaces[i] = (struct com_interface){factory->class.methods[i], object};
    *instance = object->interfaces;
    return S_OK;
}

static const void *const factory_methods[] = {
    factory_QueryInterface, factory_AddRef, factory_Release, factory_GetIids, factory_GetRuntimeClassName, factory_GetTrustLevel,
    factory_ActivateInstance
};

static struct factory factories[] = {
    {factory_methods, {
        L"Windows.UI.ViewManagement.UISettings", 6,
        {&IID_IUISettings, &IID_IUISettings2, &IID_IUISettings3, &IID_IUISettings4, &IID_IUISettings5, &IID_IUISettings6},
        {settings_methods, settings2_methods, settings3_methods, settings4_methods, settings5_methods, settings6_methods}
    }},
    {factory_methods, {
        L"Windows.UI.ViewManagement.AccessibilitySettings", 1, {&IID_IAccessibilitySettings}, {accessibility_settings_methods}
    }}
};

HRESULT WINAPI DllGetActivationFactory(HSTRING class_name, IActivationFactory **factory) {
    const WCHAR *name = WindowsGetStringRawBuffer(class_name, NULL);
    *factory = NULL;
    for (ULONG i = 0; i < COUNT(factories); i++) {
        if (!lstrcmpW(name, factories[i].class.name)) *factory = (IActivationFactory *)&factories[i];
    }
    return *factory ? S_OK : CLASS_E_CLASSNOTAVAILABLE;
}

HRESULT WINAPI DllCanUnloadNow(void) {
    return S_FALSE;
}

BOOL WINAPI DllMainCRTStartup(HINSTANCE module, DWORD reason, void *reserved) {
    if (reason == DLL_PROCESS_ATTACH) DisableThreadLibraryCalls(module);
    return TRUE;
}
