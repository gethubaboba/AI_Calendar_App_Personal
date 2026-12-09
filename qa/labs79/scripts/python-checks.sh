#!/bin/sh
set -eu
alembic upgrade head
coverage run --data-file=/artifacts/.coverage -m unittest discover -v > /artifacts/backend-tests.log 2>&1
CRITICAL='routers/events.py,routers/notes.py,services/agent_changes.py,schemas.py,password_policy.py'
coverage json --data-file=/artifacts/.coverage --include="$CRITICAL" -o /artifacts/coverage.json
coverage html --data-file=/artifacts/.coverage --include="$CRITICAL" -d /artifacts/coverage-html
coverage report --data-file=/artifacts/.coverage --include="$CRITICAL" --fail-under=60
bandit -r routers services auth.py main.py models.py db.py password_policy.py public_proxy.py -f json -o /artifacts/bandit.json --exit-zero
python /checks/gate-bandit.py
