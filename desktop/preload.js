const { contextBridge, ipcRenderer } = require('electron');

contextBridge.exposeInMainWorld('overlay', {
  setClickThrough: (v) => ipcRenderer.send('set-click-through', v),
  close: () => ipcRenderer.send('close'),
  onClickThrough: (cb) => ipcRenderer.on('click-through', (_e, v) => cb(v)),
});
