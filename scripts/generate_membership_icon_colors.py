#!/usr/bin/env python3
"""离线读取会员图标的原始像素，只更新资源清单中的 color，依赖 Pillow。"""
import argparse
import colorsys
import json
from pathlib import Path

from PIL import Image

CATALOG = Path(__file__).resolve().parents[1] / 'src/main/resources/static/membership-icons/membership-icons.json'


def dominant_color(path):
    # 合并相近色相，透明边缘、白底和白字不参与品牌色平均。
    groups = [[0, 0, 0, 0] for _ in range(12)]
    visible = chromatic = 0
    with Image.open(path) as image:
        pixels = image.convert('RGBA').getcolors(image.width * image.height)
    for count, (red, green, blue, alpha) in pixels:
        if alpha < 32:
            continue
        visible += count * alpha
        chroma = max(red, green, blue) - min(red, green, blue)
        if chroma < 32:
            continue
        chromatic += count * alpha
        hue = colorsys.rgb_to_hsv(red / 255, green / 255, blue / 255)[0]
        group = groups[int(hue * 12 + 0.5) % 12]
        weight = count * alpha * chroma
        group[0] += weight
        group[1] += weight * red
        group[2] += weight * green
        group[3] += weight * blue
    if not visible:
        raise ValueError(f'{path.name} 没有可见像素')
    # 黑白标识的深浅版本共用黑色主色，客户端按主题显示中性光晕。
    if chromatic < visible * 0.03:
        return '#000000'
    total, *channels = max(groups, key=lambda group: group[0])
    return '#' + ''.join(f'{round(channel / total):02X}' for channel in channels)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--check', action='store_true', help='只核对主色，不写文件')
    args = parser.parse_args()
    icons = json.loads(CATALOG.read_text(encoding='utf-8'))
    changed = []
    for icon in icons:
        color = dominant_color(CATALOG.parent / icon['file'])
        if icon.get('color') != color:
            changed.append(icon['key'])
            icon['color'] = color
    if args.check and changed:
        raise SystemExit('图标主色待更新 ' + ', '.join(changed))
    if changed:
        CATALOG.write_text(json.dumps(icons, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
    print(f'已核对 {len(icons)} 个会员图标，更新 {len(changed)} 个主色')


if __name__ == '__main__':
    main()
