"""Convierte SVG simples (sin transform/gradientes/CSS) a Android Vector Drawable XML."""
import re, sys, os
import xml.etree.ElementTree as ET

NAMED = {'white':'#FFFFFF','black':'#000000','red':'#FF0000','none':None,'transparent':None}

def num(v, default=0.0):
    if v is None: return default
    return float(re.sub(r'[a-z%]+$', '', v.strip()))

def color(v):
    if v is None: return None
    v = v.strip()
    if v.lower() in NAMED: return NAMED[v.lower()]
    if v.startswith('#'):
        h = v[1:]
        if len(h) == 3: h = ''.join(c*2 for c in h)
        return '#' + h.upper()
    m = re.match(r'rgb\((\d+),\s*(\d+),\s*(\d+)\)', v)
    if m: return '#%02X%02X%02X' % tuple(int(x) for x in m.groups())
    raise ValueError('color no soportado: ' + v)

def f(x): return ('%.3f' % x).rstrip('0').rstrip('.')

def shape_path(tag, a):
    if tag == 'path': return a['d']
    if tag == 'circle':
        cx, cy, r = num(a.get('cx')), num(a.get('cy')), num(a.get('r'))
        return f"M{f(cx-r)},{f(cy)}a{f(r)},{f(r)} 0 1,0 {f(2*r)},0a{f(r)},{f(r)} 0 1,0 {f(-2*r)},0Z"
    if tag == 'ellipse':
        cx, cy, rx, ry = num(a.get('cx')), num(a.get('cy')), num(a.get('rx')), num(a.get('ry'))
        return f"M{f(cx-rx)},{f(cy)}a{f(rx)},{f(ry)} 0 1,0 {f(2*rx)},0a{f(rx)},{f(ry)} 0 1,0 {f(-2*rx)},0Z"
    if tag == 'rect':
        x, y, w, h = num(a.get('x')), num(a.get('y')), num(a.get('width')), num(a.get('height'))
        rx = a.get('rx'); ry = a.get('ry')
        rx = num(rx) if rx is not None else (num(ry) if ry is not None else 0)
        ry = num(ry) if ry is not None else rx
        rx, ry = min(rx, w/2), min(ry, h/2)
        if rx <= 0: return f"M{f(x)},{f(y)}h{f(w)}v{f(h)}h{f(-w)}Z"
        return (f"M{f(x+rx)},{f(y)}h{f(w-2*rx)}a{f(rx)},{f(ry)} 0 0,1 {f(rx)},{f(ry)}v{f(h-2*ry)}"
                f"a{f(rx)},{f(ry)} 0 0,1 {f(-rx)},{f(ry)}h{f(-(w-2*rx))}a{f(rx)},{f(ry)} 0 0,1 {f(-rx)},{f(-ry)}"
                f"v{f(-(h-2*ry))}a{f(rx)},{f(ry)} 0 0,1 {f(rx)},{f(-ry)}Z")
    if tag == 'line':
        x1, y1, x2, y2 = num(a.get('x1')), num(a.get('y1')), num(a.get('x2')), num(a.get('y2'))
        dash = a.get('stroke-dasharray')
        if dash and dash.strip() != 'none':
            # Vector Drawable no admite stroke-dasharray: partimos la línea en trozos
            pat = [float(v) for v in re.split(r'[\s,]+', dash.strip()) if v]
            if len(pat) % 2: pat *= 2
            import math
            L = math.hypot(x2 - x1, y2 - y1); ux, uy = (x2 - x1) / L, (y2 - y1) / L
            d, t, i = '', 0.0, 0
            while t < L:
                seg = min(pat[i % len(pat)], L - t)
                if i % 2 == 0:
                    d += f"M{f(x1+ux*t)},{f(y1+uy*t)}L{f(x1+ux*(t+seg))},{f(y1+uy*(t+seg))}"
                t += seg; i += 1
            return d
        return f"M{f(x1)},{f(y1)}L{f(x2)},{f(y2)}"
    if tag in ('polygon', 'polyline'):
        pts = [float(p) for p in re.split(r'[\s,]+', a['points'].strip()) if p]
        pairs = list(zip(pts[0::2], pts[1::2]))
        d = 'M' + ' L'.join(f"{f(x)},{f(y)}" for x, y in pairs)
        return d + ('Z' if tag == 'polygon' else '')
    return None

INHERIT = ['fill','stroke','stroke-width','stroke-linecap','stroke-linejoin','fill-rule','opacity','fill-opacity','stroke-opacity','stroke-miterlimit']

def convert(svg_path, out_path):
    root = ET.parse(svg_path).getroot()
    vb = [float(v) for v in re.split(r'[\s,]+', root.get('viewBox').strip())]
    vw, vh = vb[2], vb[3]
    out = []
    def walk(el, inh):
        tag = el.tag.split('}')[-1]
        a = dict(inh)
        for k in INHERIT:
            if el.get(k) is not None: a[k] = el.get(k)
        if el.get('transform'): raise ValueError('transform no soportado en ' + svg_path)
        if tag in ('svg', 'g'):
            for c in el: walk(c, {k: a[k] for k in INHERIT if k in a})
            return
        if tag in ('title', 'desc', 'defs', 'metadata'): return
        d = shape_path(tag, el.attrib)
        if d is None: raise ValueError(f'etiqueta no soportada <{tag}> en {svg_path}')
        fill = color(a.get('fill', '#000000'))
        if tag in ('line', 'polyline'): fill = None if 'fill' not in el.attrib and tag == 'line' else fill
        stroke = color(a.get('stroke')) if a.get('stroke') else None
        op = num(a.get('opacity'), 1.0)
        attrs = [f'android:pathData="{d}"']
        if fill: attrs.append(f'android:fillColor="{fill}"')
        fa = op * num(a.get('fill-opacity'), 1.0)
        if fill and fa < 1: attrs.append(f'android:fillAlpha="{f(fa)}"')
        if stroke:
            attrs.append(f'android:strokeColor="{stroke}"')
            attrs.append(f'android:strokeWidth="{f(num(a.get("stroke-width"), 1.0))}"')
            sa = op * num(a.get('stroke-opacity'), 1.0)
            if sa < 1: attrs.append(f'android:strokeAlpha="{f(sa)}"')
            if a.get('stroke-linecap'): attrs.append(f'android:strokeLineCap="{a["stroke-linecap"]}"')
            if a.get('stroke-linejoin'): attrs.append(f'android:strokeLineJoin="{a["stroke-linejoin"]}"')
        if a.get('fill-rule') == 'evenodd': attrs.append('android:fillType="evenOdd"')
        if not fill and not stroke: return
        out.append('    <path\n        ' + '\n        '.join(attrs) + ' />')
    walk(root, {})
    xml = (f'<?xml version="1.0" encoding="utf-8"?>\n'
           f'<!-- Generado a partir de {os.path.basename(svg_path)} (sprite creado con Gemini) -->\n'
           f'<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
           f'    android:width="{f(vw)}dp"\n    android:height="{f(vh)}dp"\n'
           f'    android:viewportWidth="{f(vw)}"\n    android:viewportHeight="{f(vh)}">\n'
           + '\n'.join(out) + '\n</vector>\n')
    open(out_path, 'w', encoding='utf-8').write(xml)
    return len(out)

if __name__ == '__main__':
    src, dst = sys.argv[1], sys.argv[2]
    os.makedirs(dst, exist_ok=True)
    for folder in sorted(os.listdir(src)):
        if folder.startswith('_'): continue
        p = os.path.join(src, folder)
        if not os.path.isdir(p): continue
        for fn in sorted(os.listdir(p)):
            if not fn.endswith('.svg'): continue
            name = fn[:-4]
            if folder == 'comunes' and not name.startswith('pecio'): name = 'icono_' + name
            n = convert(os.path.join(p, fn), os.path.join(dst, name + '.xml'))
            print(f'{folder}/{fn} -> {name}.xml ({n} formas)')
