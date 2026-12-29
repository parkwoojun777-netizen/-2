/*
 * Lets Windows programs receive the mouse as a pointer (EnableMouseInPointer), for which Wine 10.10 only has stubs that fail.
 * The Input System of newer Unity versions takes the position, the buttons and the wheel of the mouse from these messages
 * only, so without them games react to the keyboard, but not to the mouse.
 *
 * user32.dll forwards the calls of these functions to this library, see user32.py.
 *
 * Based on dlls/win32u/input.c and dlls/win32u/message.c of Wine 12.0-rc3:
 * Copyright 1993, 1994 Alexandre Julliard and the other authors of Wine
 *
 * This library is free software; you can redistribute it and/or modify it under the terms of the GNU Lesser General Public
 * License as published by the Free Software Foundation; either version 2.1 of the License, or (at your option) any later
 * version.
 *
 * This library is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty
 * of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU Lesser General Public License for more details.
 */
/* This library provides some functions of user32.dll itself. */
#define _USER32_
#include <windows.h>

#define COUNT(array) (sizeof(array) / sizeof(*(array)))
/* Windows always gives this number to the mouse. */
#define MOUSE_ID 1
#define HIMETRIC_PER_INCH 2540

static const struct { WORD key; WORD flag; DWORD down; DWORD up; } buttons[] = {
    {MK_LBUTTON, POINTER_MESSAGE_FLAG_FIRSTBUTTON, POINTER_CHANGE_FIRSTBUTTON_DOWN, POINTER_CHANGE_FIRSTBUTTON_UP},
    {MK_RBUTTON, POINTER_MESSAGE_FLAG_SECONDBUTTON, POINTER_CHANGE_SECONDBUTTON_DOWN, POINTER_CHANGE_SECONDBUTTON_UP},
    {MK_MBUTTON, POINTER_MESSAGE_FLAG_THIRDBUTTON, POINTER_CHANGE_THIRDBUTTON_DOWN, POINTER_CHANGE_THIRDBUTTON_UP},
    {MK_XBUTTON1, POINTER_MESSAGE_FLAG_FOURTHBUTTON, POINTER_CHANGE_FOURTHBUTTON_DOWN, POINTER_CHANGE_FOURTHBUTTON_UP},
    {MK_XBUTTON2, POINTER_MESSAGE_FLAG_FIFTHBUTTON, POINTER_CHANGE_FIFTHBUTTON_DOWN, POINTER_CHANGE_FIFTHBUTTON_UP}
};

/* Whether the program wants pointers, or -1 as long as it has not decided. */
static LONG enabled = -1;
/* Only the thread with the windows of the game changes these. */
static WORD pressed_buttons;
static POINTER_INFO last_pointer;
static int dpi_x, dpi_y;

/* The buttons that a message about the mouse reports as pressed. */
static WORD get_buttons(const MSG *msg) {
    WORD result = 0;
    for (ULONG i = 0; i < COUNT(buttons); i++) {
        if (GET_KEYSTATE_WPARAM(msg->wParam) & buttons[i].key) result |= buttons[i].flag;
    }
    return result;
}

static void remember_pointer(const MSG *msg, UINT message, WORD flags) {
    LARGE_INTEGER counter;
    POINTER_INFO info = {0};

    info.pointerType = PT_MOUSE;
    info.pointerId = MOUSE_ID;
    info.frameId = last_pointer.frameId + 1;
    info.pointerFlags = flags;
    if (message == WM_POINTERDOWN) info.pointerFlags |= POINTER_FLAG_DOWN;
    else if (message == WM_POINTERUP) info.pointerFlags |= POINTER_FLAG_UP;
    else info.pointerFlags |= POINTER_FLAG_UPDATE;
    info.sourceDevice = INVALID_HANDLE_VALUE;
    info.hwndTarget = msg->hwnd;
    info.ptPixelLocation = info.ptPixelLocationRaw = msg->pt;
    info.ptHimetricLocation.x = MulDiv(msg->pt.x, HIMETRIC_PER_INCH, dpi_x);
    info.ptHimetricLocation.y = MulDiv(msg->pt.y, HIMETRIC_PER_INCH, dpi_y);
    info.ptHimetricLocationRaw = info.ptHimetricLocation;
    info.dwTime = msg->time;
    info.historyCount = 1;
    QueryPerformanceCounter(&counter);
    info.PerformanceCount = counter.QuadPart;
    for (ULONG i = 0; i < COUNT(buttons); i++) {
        if (flags & ~last_pointer.pointerFlags & buttons[i].flag) info.ButtonChangeType |= buttons[i].down;
        if (last_pointer.pointerFlags & ~flags & buttons[i].flag) info.ButtonChangeType |= buttons[i].up;
    }
    last_pointer = info;
}

/* Windows sends a pointer message right before the message about the mouse. */
static void send_pointer_message(const MSG *msg) {
    WORD flags = POINTER_MESSAGE_FLAG_INRANGE, now_pressed = get_buttons(msg);
    UINT message;

    switch (msg->message) {
        case WM_MOUSEMOVE:
            message = WM_POINTERUPDATE;
            break;
        case WM_LBUTTONDOWN:
        case WM_LBUTTONDBLCLK:
        case WM_RBUTTONDOWN:
        case WM_RBUTTONDBLCLK:
        case WM_MBUTTONDOWN:
        case WM_MBUTTONDBLCLK:
        case WM_XBUTTONDOWN:
        case WM_XBUTTONDBLCLK:
            /* The pointer goes down with the first button and up with the last one. */
            message = now_pressed & (now_pressed - 1) ? WM_POINTERUPDATE : WM_POINTERDOWN;
            break;
        case WM_LBUTTONUP:
        case WM_RBUTTONUP:
        case WM_MBUTTONUP:
        case WM_XBUTTONUP:
            message = now_pressed ? WM_POINTERUPDATE : WM_POINTERUP;
            break;
        case WM_NCLBUTTONUP:
        case WM_NCRBUTTONUP:
        case WM_NCMBUTTONUP:
        case WM_NCXBUTTONUP:
            /* The game would never learn that the player lets go of the mouse over the frame of the window. */
            if (!pressed_buttons) return;
            now_pressed = 0;
            message = WM_POINTERUP;
            break;
        case WM_MOUSEWHEEL:
        case WM_MOUSEHWHEEL:
            message = msg->message == WM_MOUSEWHEEL ? WM_POINTERWHEEL : WM_POINTERHWHEEL;
            SendMessageW(msg->hwnd, message, MAKEWPARAM(MOUSE_ID, HIWORD(msg->wParam)), MAKELPARAM(msg->pt.x, msg->pt.y));
            return;
        default:
            return;
    }

    if (now_pressed) flags |= now_pressed | POINTER_MESSAGE_FLAG_INCONTACT;
    if (message == WM_POINTERDOWN || (message == WM_POINTERUPDATE && !now_pressed)) flags |= POINTER_MESSAGE_FLAG_PRIMARY;
    pressed_buttons = now_pressed;

    remember_pointer(msg, message, flags);
    SendMessageW(msg->hwnd, message, MAKEWPARAM(MOUSE_ID, flags), MAKELPARAM(msg->pt.x, msg->pt.y));
}

static LRESULT CALLBACK on_message(int code, WPARAM removed, LPARAM param) {
    if (code == HC_ACTION && removed == PM_REMOVE) send_pointer_message((const MSG *)param);
    return CallNextHookEx(NULL, code, removed, param);
}

BOOL WINAPI EnableMouseInPointer(BOOL enable) {
    HMODULE module;
    HDC screen;
    LONG previous = InterlockedCompareExchange(&enabled, !!enable, -1);
    if (previous != -1) {
        if (previous == !!enable) return TRUE;
        SetLastError(ERROR_ACCESS_DENIED);
        return FALSE;
    }
    if (!enable) return TRUE;

    screen = GetDC(NULL);
    dpi_x = GetDeviceCaps(screen, LOGPIXELSX);
    dpi_y = GetDeviceCaps(screen, LOGPIXELSY);
    ReleaseDC(NULL, screen);

    /* The hook must not outlive this library. */
    GetModuleHandleExW(GET_MODULE_HANDLE_EX_FLAG_FROM_ADDRESS | GET_MODULE_HANDLE_EX_FLAG_PIN, (const WCHAR *)on_message, &module);
    if (SetWindowsHookExW(WH_GETMESSAGE, on_message, NULL, GetCurrentThreadId())) return TRUE;
    InterlockedExchange(&enabled, -1);
    return FALSE;
}

BOOL WINAPI IsMouseInPointerEnabled(void) {
    return enabled == 1;
}

BOOL WINAPI GetPointerInfo(UINT32 id, POINTER_INFO *info) {
    if (!info || id != MOUSE_ID || !last_pointer.pointerId) {
        SetLastError(ERROR_INVALID_PARAMETER);
        return FALSE;
    }
    *info = last_pointer;
    return TRUE;
}

BOOL WINAPI DllMainCRTStartup(HINSTANCE module, DWORD reason, void *reserved) {
    if (reason == DLL_PROCESS_ATTACH) DisableThreadLibraryCalls(module);
    return TRUE;
}
