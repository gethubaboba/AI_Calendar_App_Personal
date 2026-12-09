#!/bin/sh
set -eu
node scripts/serve.cjs &
site_pid=$!
trap 'kill "$site_pid"' EXIT INT TERM
node -e 'const u="http://127.0.0.1:18030/health"; (async()=>{for(let i=0;i<100;i++){try{if((await fetch(u)).ok)return;}catch{}await new Promise(r=>setTimeout(r,100));}throw Error("QA static server did not start");})();'
node scripts/lighthouse.mjs
