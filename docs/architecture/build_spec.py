"""Insert the PT-1742 architecture excerpts and UML figures into the existing DOCX.

Uses only the Python standard library. Other report sections and document assets
are retained. Render the PlantUML sources before running this script.
"""
from pathlib import Path
import re
import struct
import zipfile
from xml.dom import minidom

ROOT = Path(__file__).resolve().parents[2]
HERE = Path(__file__).resolve().parent
REPORT = ROOT / 'docs/TQS26- Product Specs report.docx'
W = 'http://schemas.openxmlformats.org/wordprocessingml/2006/main'
R = 'http://schemas.openxmlformats.org/officeDocument/2006/relationships'
P = 'http://schemas.openxmlformats.org/package/2006/relationships'
DRAW = 'http://schemas.openxmlformats.org/drawingml/2006/main'
WP = 'http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing'
PIC = 'http://schemas.openxmlformats.org/drawingml/2006/picture'
SECTIONS = {'3.1 Conceptual model': 'Conceptual model', '3.3 Special lifecycles': 'Special lifecycles',
            '4.1 Key requirements and constraints': 'Key requirements and constraints', '4.3 Architecture view': 'Architecture view'}


def text(node):
    return ''.join(t.firstChild.data if t.firstChild else '' for t in node.getElementsByTagNameNS(W, 't'))


def build():
    with zipfile.ZipFile(REPORT) as archive:
        entries = [(info, archive.read(info.filename)) for info in archive.infolist()]
    original = {info.filename: data for info, data in entries}
    document = minidom.parseString(original['word/document.xml'])
    relationships = minidom.parseString(original['word/_rels/document.xml.rels'])
    settings = minidom.parseString(original['word/settings.xml'])
    body = document.getElementsByTagNameNS(W, 'body')[0]
    final_section = next(n for n in body.childNodes if n.nodeType == n.ELEMENT_NODE and n.localName == 'sectPr')
    portrait = final_section.cloneNode(True)
    media = {}
    # Replacement removes previous generated sections. Clean their image relationships too.
    for node in list(relationships.documentElement.childNodes):
        if node.nodeType == node.ELEMENT_NODE and node.getAttribute('Id').startswith('rIdPT1742'):
            relationships.documentElement.removeChild(node)
    for prefix, uri in [('a', DRAW), ('wp', WP), ('pic', PIC), ('r', R)]:
        document.documentElement.setAttribute('xmlns:' + prefix, uri)
    generated_names = {p.stem + '.png' for p in HERE.glob('*.puml')}
    drawing_id = max([int(n.getAttribute('id')) for n in document.getElementsByTagNameNS(WP, 'docPr')
                      if n.getAttribute('name') not in generated_names] or [0]) + 1

    def element(namespace, name, attributes=None):
        result = document.createElementNS(namespace, name)
        for key, value in (attributes or {}).items():
            result.setAttribute(key, str(value))
        return result

    def paragraph(value='', style=None):
        p = element(W, 'w:p')
        if style:
            prop = element(W, 'w:pPr'); prop.appendChild(element(W, 'w:pStyle', {'w:val': style})); p.appendChild(prop)
        run = element(W, 'w:r'); t = element(W, 'w:t', {'xml:space': 'preserve'})
        t.appendChild(document.createTextNode(value)); run.appendChild(t); p.appendChild(run)
        return p

    def section_break(landscape=False):
        section = portrait.cloneNode(True)
        number = section.getElementsByTagNameNS(W, 'pgNumType')
        if number and number[0].hasAttribute('w:start'):
            number[0].removeAttribute('w:start')
        size = section.getElementsByTagNameNS(W, 'pgSz')[0]
        if landscape:
            # A3 landscape foldouts preserve UML label sizes in print.
            size.setAttribute('w:w', '23811'); size.setAttribute('w:h', '16838'); size.setAttribute('w:orient', 'landscape')
        p = element(W, 'w:p'); prop = element(W, 'w:pPr'); prop.appendChild(section); p.appendChild(prop)
        return p

    def figure(caption, filename):
        nonlocal drawing_id
        image = HERE / filename
        data = image.read_bytes()
        if data[:8] != b'\x89PNG\r\n\x1a\n':
            raise ValueError(f'Not a PNG: {image}')
        width, height = struct.unpack('>II', data[16:24])
        ratio = min(14.8 / width, 8.8 / height)
        cx, cy = round(width * ratio * 914400), round(height * ratio * 914400)
        rid = 'rIdPT1742' + filename.replace('-', '').replace('.', '')
        target = 'media/pt1742-' + filename
        rel = relationships.createElementNS(P, 'Relationship')
        for key, value in {'Id': rid, 'Type': R + '/image', 'Target': target}.items(): rel.setAttribute(key, value)
        relationships.documentElement.appendChild(rel); media['word/' + target] = data
        p = paragraph(); prop = element(W, 'w:pPr'); prop.appendChild(element(W, 'w:jc', {'w:val': 'center'})); p.insertBefore(prop, p.firstChild)
        run = p.getElementsByTagNameNS(W, 'r')[0]
        drawing = element(W, 'w:drawing'); inline = element(WP, 'wp:inline', {'distT': 0, 'distB': 0, 'distL': 0, 'distR': 0})
        inline.appendChild(element(WP, 'wp:extent', {'cx': cx, 'cy': cy}))
        inline.appendChild(element(WP, 'wp:docPr', {'id': drawing_id, 'name': filename, 'descr': caption})); drawing_id += 1
        graphic = element(DRAW, 'a:graphic'); graphic_data = element(DRAW, 'a:graphicData', {'uri': PIC})
        picture = element(PIC, 'pic:pic'); nv = element(PIC, 'pic:nvPicPr')
        nv.appendChild(element(PIC, 'pic:cNvPr', {'id': 0, 'name': filename})); nv.appendChild(element(PIC, 'pic:cNvPicPr')); picture.appendChild(nv)
        fill = element(PIC, 'pic:blipFill'); fill.appendChild(element(DRAW, 'a:blip', {'r:embed': rid}))
        stretch = element(DRAW, 'a:stretch'); stretch.appendChild(element(DRAW, 'a:fillRect')); fill.appendChild(stretch); picture.appendChild(fill)
        shape = element(PIC, 'pic:spPr'); transform = element(DRAW, 'a:xfrm')
        transform.appendChild(element(DRAW, 'a:off', {'x': 0, 'y': 0})); transform.appendChild(element(DRAW, 'a:ext', {'cx': cx, 'cy': cy})); shape.appendChild(transform)
        geometry = element(DRAW, 'a:prstGeom', {'prst': 'rect'}); geometry.appendChild(element(DRAW, 'a:avLst')); shape.appendChild(geometry); picture.appendChild(shape)
        graphic_data.appendChild(picture); graphic.appendChild(graphic_data); inline.appendChild(graphic); drawing.appendChild(inline); run.appendChild(drawing)
        return [section_break(), p, paragraph(caption, 'Caption'), section_break(landscape=True)]

    content = (HERE / 'architecture-view.md').read_text()
    snapshot = content.split('\n\n', 2)[1].replace('`', '')
    blocks = {}
    for title, value in re.findall(r'^## ([^\n]+)\n(.*?)(?=^## |\Z)', content, re.M | re.S):
        blocks[title] = value.strip()
    for title, existing in SECTIONS.items():
        headings = [p for p in body.childNodes if p.nodeType == p.ELEMENT_NODE and p.localName == 'p'
                    and text(p) == existing and p.getElementsByTagNameNS(W, 'pStyle')]
        if len(headings) != 1: raise ValueError(f'Expected one report heading: {existing}')
        heading = headings[0]; next_node = heading.nextSibling
        while next_node is not None:
            if next_node == final_section: break
            if next_node.nodeType == next_node.ELEMENT_NODE and next_node.localName == 'p':
                style = next_node.getElementsByTagNameNS(W, 'pStyle')
                if style and style[0].getAttribute('w:val') in ['Heading1', 'Heading2']: break
            delete = next_node; next_node = next_node.nextSibling; body.removeChild(delete)
        new_nodes = [paragraph(snapshot)] if title.startswith('3.1') else []
        for block in blocks[title].split('\n\n'):
            if block.startswith('!['):
                match = re.fullmatch(r'!\[(.+)\]\((.+)\)', block)
                if not match: raise ValueError(f'Invalid figure reference: {block}')
                new_nodes += figure(*match.groups())
            elif block.startswith('### '): new_nodes.append(paragraph(block[4:], 'Heading3'))
            else: new_nodes.append(paragraph(block.replace('\n', ' ').replace('`', '')))
        for node in new_nodes: body.insertBefore(node, next_node)
    # Continue numbering across the generated sections and update the TOC on open.
    for node in final_section.getElementsByTagNameNS(W, 'pgNumType'):
        if node.hasAttribute('w:start'): node.removeAttribute('w:start')
    updates = settings.getElementsByTagNameNS(W, 'updateFields')
    update = updates[0] if updates else settings.createElementNS(W, 'w:updateFields')
    update.setAttribute('w:val', 'true')
    if not updates: settings.documentElement.appendChild(update)
    for node in document.getElementsByTagNameNS(W, 'fldChar'):
        if node.getAttribute('w:fldCharType') == 'begin': node.setAttribute('w:dirty', 'true')
    for p in body.childNodes:
        if p.nodeType == p.ELEMENT_NODE and p.localName == 'p' and text(p) == 'Draft — 2026-11-15':
            nodes = p.getElementsByTagNameNS(W, 't')
            for i, t in enumerate(nodes):
                if t.firstChild: t.firstChild.data = 'Draft — architecture updated 2026-12-14 (PT-1742)' if i == 0 else ''
    changed = {'word/document.xml': document.toxml(encoding='UTF-8'),
               'word/_rels/document.xml.rels': relationships.toxml(encoding='UTF-8'),
               'word/settings.xml': settings.toxml(encoding='UTF-8')}
    with zipfile.ZipFile(REPORT, 'w') as archive:
        for info, data in entries:
            if not info.filename.startswith('word/media/pt1742-'): archive.writestr(info, changed.get(info.filename, data))
        for name, data in media.items(): archive.writestr(name, data, compress_type=zipfile.ZIP_DEFLATED)
    print('Updated sections 3.1, 3.3, 4.1 and 4.3 with four embedded UML figures.')


if __name__ == '__main__':
    build()
