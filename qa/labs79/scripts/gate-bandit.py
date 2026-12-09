import json
from pathlib import Path
report = json.loads(Path('/artifacts/bandit.json').read_text())
findings = [r for r in report['results'] if r['issue_severity'] in {'MEDIUM', 'HIGH'}]
print(f'Bandit medium/high findings: {len(findings)}')
raise SystemExit(1 if findings else 0)
