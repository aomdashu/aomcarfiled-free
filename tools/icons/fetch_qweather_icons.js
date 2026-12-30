// m113 溯源脚本：把和风天气官方 SVG 图标取下来、栅格化成 assets/weather/*.webp。
//
// 只在需要**重取图标**时手工跑，不参与构建（构建要求离线可重复，见 tools/checks/run.sh）。
//
//   npm i @resvg/resvg-js
//   node tools/icons/fetch_qweather_icons.js
//
// 源：https://github.com/qwd/Icons （MIT；许可正本随包进 assets/weather/LICENSE.txt）
// 处理：SVG 16×16 视框、fill="currentColor" → 白色；resvg 渲成 192×192；
//      再交给 Pillow 转无损 WebP（见文件末尾提示）。192px 是按车机最大用例反推的：
//      时间卡 iconOnly 的图标边长 = 卡片短边 × 1.08，1280×720@1.75 下约 180px。
const fs = require('fs');
const path = require('path');
const { Resvg } = require('@resvg/resvg-js');

// 随包的 19 个码；顺序必须与 data/WeatherIconCode.CODES 一致（离线套件会核对）。
const CODES = ['100', '150', '101', '151', '104', '309', '305', '306', '307', '300',
  '302', '304', '313', '400', '401', '402', '407', '501', '999'];

const SIZE = 192;
const OUT = path.join(__dirname, '..', '..', 'app', 'src', 'main', 'assets', 'weather');

async function fetchSvg(code) {
  // raw.githubusercontent.com 在部分网络下 TLS 握手失败，这里走 api 的 raw 通道。
  const url = `https://api.github.com/repos/qwd/Icons/contents/icons/${code}.svg`;
  const r = await fetch(url, {
    headers: { Accept: 'application/vnd.github.raw', 'User-Agent': 'legacy-home-icons' }
  });
  if (!r.ok) throw new Error(`${code}: HTTP ${r.status}`);
  return (await r.text()).replace(/currentColor/g, '#ffffff');
}

(async () => {
  fs.mkdirSync(OUT, { recursive: true });
  for (const code of CODES) {
    const svg = await fetchSvg(code);
    const png = new Resvg(svg, {
      fitTo: { mode: 'width', value: SIZE },
      background: 'rgba(0,0,0,0)'   // 透明底：运行时靠 alpha 着色
    }).render().asPng();
    fs.writeFileSync(path.join(OUT, `${code}.png`), png);
    console.log(`ok ${code}.png ${png.length} B`);
  }
  console.log('\n下一步：把 *.png 转成无损 WebP，删掉 png。');
  console.log('  python -c "import glob,os;from PIL import Image;'
    + '[Image.open(f).convert(\'RGBA\').save(f[:-4]+\'.webp\',\'WEBP\',lossless=True,quality=100,method=6) for f in glob.glob(r\''
    + OUT + '/*.png\')]"');
})();
