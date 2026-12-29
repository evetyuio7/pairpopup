#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
classes=$(mktemp -d)
trap 'rm -rf "$classes"' EXIT
src=app/src/main/java/com/caustic/launcher
javac -d "$classes" "$src/License.java" "$src/FrameBudget.java" tools/Issuer.java tools/CoreChecks.java
java -cp "$classes" com.caustic.launcher.CoreChecks
python3 - "$src" <<'PY'
from pathlib import Path
import sys
src=Path(sys.argv[1])
home=(src/'Home.java').read_text()
resume=home.split('void onResume(){',1)[1].split('\n }',1)[0]
for marker in ('getPackageManager','queryIntentActivities','loadLabel','loadIcon','Bitmap','discover','render(','save(','p.','JSON','startListening'):
    assert marker not in resume, marker
assert 'new RuntimeShader(' not in (src/'Optics.java').read_text().split('static class Lens')[1]
assert 'new RuntimeShader(' not in (src/'GlassClock.java').read_text()
assert 'uses-permission' not in (src.parents[3]/'AndroidManifest.xml').read_text()
print('PASS: warm path, shader construction and manifest source guards')
PY
