// 데스크톱 오버레이: 투명 + 항상 위 + 클릭 통과 창으로 포즈 인형을 띄운다.
const { app, BrowserWindow, globalShortcut, ipcMain } = require('electron');
const path = require('path');

let win;
let clickThrough = false;

function createWindow() {
  win = new BrowserWindow({
    width: 520,
    height: 860,
    transparent: true,
    frame: false,
    hasShadow: false,
    alwaysOnTop: true,
    backgroundColor: '#00000000',
    webPreferences: { preload: path.join(__dirname, 'preload.js') },
  });
  win.setAlwaysOnTop(true, 'screen-saver');
  win.loadFile(path.join(__dirname, '..', 'index.html'), { query: { overlay: '1' } });
}

function setClickThrough(v) {
  clickThrough = v;
  win.setIgnoreMouseEvents(v, { forward: true });
  win.webContents.send('click-through', v);
}

app.whenReady().then(() => {
  createWindow();
  // 잠금(클릭 통과) 켜기/끄기
  globalShortcut.register('CommandOrControl+Shift+L', () => setClickThrough(!clickThrough));
  // 창 전체 투명도
  globalShortcut.register('CommandOrControl+Shift+Up', () => win.setOpacity(Math.min(1, win.getOpacity() + 0.1)));
  globalShortcut.register('CommandOrControl+Shift+Down', () => win.setOpacity(Math.max(0.1, win.getOpacity() - 0.1)));
  // 숨기기/보이기
  globalShortcut.register('CommandOrControl+Shift+H', () => (win.isVisible() ? win.hide() : win.show()));

  ipcMain.on('set-click-through', (_e, v) => setClickThrough(!!v));
  ipcMain.on('close', () => app.quit());
});

app.on('will-quit', () => globalShortcut.unregisterAll());
app.on('window-all-closed', () => app.quit());
