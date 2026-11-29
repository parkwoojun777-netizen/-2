// 앱(APK) 패키징용: 웹 파일을 www/ 로 복사
import fs from 'node:fs';
const out = 'www';
fs.rmSync(out, { recursive: true, force: true });
for (const p of ['index.html', 'style.css', 'manifest.webmanifest', 'sw.js', 'js', 'icons', 'sample']) fs.cpSync(p, `${out}/${p}`, { recursive: true });
console.log('www/ 준비 완료');
