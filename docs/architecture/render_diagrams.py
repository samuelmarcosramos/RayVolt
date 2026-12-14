"""Render editable UML to PNG/SVG with the pinned PlantUML/Graphviz container."""
from pathlib import Path
import shutil
import subprocess
import tempfile
import uuid

HERE = Path(__file__).resolve().parent
IMAGE = 'plantuml/plantuml:1.2026.10@sha256:2cf2f097652701319e29b9e6a809e68d4ddb06fbeeb696705c097da8fa6d0507'


def main():
    name = 'rayvolt-docs-uml-' + uuid.uuid4().hex[:8]
    command = ('java -Djava.awt.headless=true -jar /opt/plantuml.jar -failfast2 -tpng /diagrams/*.puml && '
               'java -Djava.awt.headless=true -jar /opt/plantuml.jar -failfast2 -tsvg /diagrams/*.puml')
    subprocess.run(['docker', 'create', '--name', name, '--user', '0', '--entrypoint', 'sh', IMAGE, '-c', command],
                   check=True, capture_output=True)
    try:
        with tempfile.TemporaryDirectory() as source, tempfile.TemporaryDirectory() as output:
            diagrams = list(HERE.glob('*.puml'))
            for diagram in diagrams: shutil.copy(diagram, source)
            subprocess.run(['docker', 'cp', source + '/.', name + ':/diagrams'], check=True, capture_output=True)
            subprocess.run(['docker', 'start', '-a', name], check=True)
            exit_code = subprocess.check_output(['docker', 'inspect', name, '--format', '{{.State.ExitCode}}'], text=True).strip()
            if exit_code != '0': raise RuntimeError(f'PlantUML exited with {exit_code}')
            subprocess.run(['docker', 'cp', name + ':/diagrams/.', output], check=True, capture_output=True)
            for diagram in diagrams:
                for extension in ['png', 'svg']:
                    generated = Path(output) / diagram.with_suffix('.' + extension).name
                    if not generated.is_file(): raise RuntimeError(f'Missing generated figure: {generated.name}')
                    shutil.copy(generated, HERE / generated.name)
    finally:
        subprocess.run(['docker', 'rm', '-f', name], check=True, capture_output=True)
    print('Rendered four UML diagrams to PNG and SVG.')


if __name__ == '__main__':
    main()
