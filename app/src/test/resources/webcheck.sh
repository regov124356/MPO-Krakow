#!/usr/bin/env bash
dir=/tmp/webcheck
mkdir -p "$dir"
echo "node $(node --version)"
npm install --silent --no-audit --no-fund --prefix "$dir" pdfjs-dist@6.5.438 > "$dir/npm.log" 2>&1 || tail -20 "$dir/npm.log"
cp ../docs/parser.js "$dir/parser.mjs"
cp src/test/resources/webcheck.mjs "$dir/check.mjs"
cd "$dir" && node check.mjs 2>&1 | grep -v -i "warning"
