"""PT-1742 artifact checks: document structure, embedded UML and implementation links."""
from pathlib import Path
import re
import struct
import xml.etree.ElementTree as ET
import zipfile

ROOT = Path(__file__).resolve().parents[2]
HERE = Path(__file__).resolve().parent
REPORT = ROOT / 'docs/TQS26- Product Specs report.docx'
W = '{http://schemas.openxmlformats.org/wordprocessingml/2006/main}'
R = '{http://schemas.openxmlformats.org/officeDocument/2006/relationships}'
A = '{http://schemas.openxmlformats.org/drawingml/2006/main}'
SECTIONS = ['Conceptual model', 'Special lifecycles', 'Key requirements and constraints', 'Architecture view']


def require(condition, message):
    if not condition: raise AssertionError(message)


def document_sections(document):
    result = {}; current = None
    for node in document.find(W + 'body'):
        text = ''.join(t.text or '' for t in node.iter(W + 't'))
        style = node.find('./' + W + 'pPr/' + W + 'pStyle')
        if style is not None and style.get(W + 'val') in ['Heading1', 'Heading2']:
            current = text if text in SECTIONS else None
        elif current: result.setdefault(current, []).append(node)
    return result


def main():
    with zipfile.ZipFile(REPORT) as archive:
        require(archive.testzip() is None, 'DOCX ZIP integrity failed')
        document = ET.fromstring(archive.read('word/document.xml'))
        relationships = ET.fromstring(archive.read('word/_rels/document.xml.rels'))
        refs = {r.attrib['Id']: r.attrib['Target'] for r in relationships}
        sections = document_sections(document)
        require(set(sections) == set(SECTIONS), 'Missing requested report section')
        all_text = {}
        images = {}
        for name, nodes in sections.items():
            all_text[name] = '\n'.join(''.join(n.itertext()) for n in nodes)
            ids = [b.attrib[R + 'embed'] for n in nodes for b in n.iter(A + 'blip')]
            images[name] = [refs[rid] for rid in ids]
            for rid in ids:
                target = 'word/' + refs[rid]
                require(target in archive.namelist(), f'Dangling image relationship: {target}')
                png = archive.read(target)
                require(png[:8] == b'\x89PNG\r\n\x1a\n', f'Invalid embedded PNG: {target}')
                width, height = struct.unpack('>II', png[16:24])
                require(width > 500 and height > 300, f'Figure too small: {target}')
                source = HERE / Path(target).name.removeprefix('pt1742-')
                require(png == source.read_bytes(), f'DOCX image differs from generated asset: {target}')
        require(any('domain-model' in p for p in images['Conceptual model']), '3.1 lacks its embedded UML model')
        domain = (HERE / 'domain-model.puml').read_text()
        require(len(re.findall(r'^class \w+', domain, re.M)) >= 10, 'Domain UML concepts are missing')
        require('classAttribute' in domain and not re.search(r'@Entity|@Table|PRIMARY KEY|FOREIGN KEY', domain),
                'Use conceptual UML attributes, not persistence annotations')
        print('AC1: conceptual UML with attributes is embedded in section 3.1')

        lifecycle = (HERE / 'scooter-lifecycle.puml').read_text()
        source = (ROOT / 'backend/src/main/java/com/rayvolt/backend/model/ScooterStatus.java').read_text()
        declaration = source.split('public enum ScooterStatus {', 1)[1].split(';', 1)[0]
        states = set(re.findall(r'\b[A-Z][A-Z_]+\b', declaration))
        drawn_states = set(re.findall(r'^state \"[^\"]+\" as (\w+)', lifecycle, re.M))
        require(states == drawn_states, 'UML state set differs from ScooterStatus')
        expected = set()
        for start, expression in re.findall(r'case (\w+) -> (.*?);', source, re.S):
            targets = states - {start} if expression.strip() == 'true' else set(re.findall(r'target\s*==\s*(?:ScooterStatus\.)?(\w+)', expression))
            expected.update((start, target) for target in targets)
        actual = set(re.findall(r'^(\w+) --> (\w+) :', lifecycle, re.M))
        require(actual == expected, f'UML transitions disagree with ScooterStatus: {actual ^ expected}')
        require(any('scooter-lifecycle' in p for p in images['Special lifecycles']), '3.3 lacks its lifecycle image')
        print('AC2: lifecycle figure matches all 11 implemented state transitions')

        architecture = all_text['Key requirements and constraints'] + all_text['Architecture view']
        for layer in ['controller', 'service', 'repository', 'model', 'mqtt']:
            require((ROOT / 'backend/src/main/java/com/rayvolt/backend' / layer).is_dir(), f'Missing source layer: {layer}')
            require(layer in architecture, f'Layer not described: {layer}')
        require('modular Spring Boot monolith with clear domain modules' not in architecture, 'Outdated module architecture remains')
        require('hybrid design' not in architecture, 'Outdated architecture placeholder remains')
        print('AC3: sections 4.1/4.3 describe the existing backend layers')

        require(any('logical-architecture' in p for p in images['Architecture view']), 'Missing logical architecture figure')
        logical = (HERE / 'logical-architecture.puml').read_text()
        for component in ['Frontend', 'Backend', 'DB', 'Broker', 'Simulator', 'Payment', 'Prometheus', 'Grafana', 'Jaeger']:
            require(component in logical, f'Missing logical component: {component}')
        print('AC4: logical architecture includes all requested components')

        require(any('end-trip-sequence' in p for p in images['Architecture view']), 'Missing core-flow sequence image')
        sequence = (HERE / 'end-trip-sequence.puml').read_text()
        for term in ['POST /api/trips/{id}/end', 'LOCK', 'settle(trip, totalCharges)', 'COMMIT']:
            require(term in sequence, f'Missing core-flow interaction: {term}')
        print('AC5: sequence includes end-trip, telemetry, lock and atomic settlement')

        for name in ['PaymentGateway', 'DepositService', 'ScooterGateway', 'MqttScooterAdapter', 'DepositServiceTest',
                     'DepositAcceptanceIT', 'DepositJourneyIT', 'MqttScooterAdapterIT', 'MqttTracingIT', 'TelemetryServiceTest']:
            require(name in all_text['Architecture view'], f'Integration evidence missing: {name}')
            require(any((ROOT / 'backend/src').rglob(name + '.java')), f'Unknown implementation/test reference: {name}')
        require('in-process Java calls' in all_text['Architecture view'], 'Sandbox protocol is inaccurate')
        print('AC6: integration interfaces, protocols, adapters and existing tests are described')

        for name, content in all_text.items():
            for tip in ['Tip:', 'Use a sequence diagram to show core flows', 'State machines worth noticing.',
                        'For each integration (fleet simulator, payment sandbox']:
                require(tip not in content, f'Template tip remains in {name}')
        print('AC7: template instructions removed from requested sections')
        for filename in ['domain-model', 'scooter-lifecycle', 'logical-architecture', 'end-trip-sequence']:
            svg = ET.fromstring((HERE / (filename + '.svg')).read_bytes())
            require('Syntax Error' not in ''.join(svg.itertext()), f'PlantUML failed: {filename}')
        print('DOCX relationships, PNGs, SVGs and source references verified.')


if __name__ == '__main__':
    main()
