Run from the repository root with Node.js 24:

npm install --prefix .tools/editor-dom --no-save --ignore-scripts --no-audit --no-fund linkedom@0.18.15
node --test src/test/js/editor.test.cjs

These are logic and DOM integration tests, not browser rendering tests.
The DOM adapter supplies missing select.value and dialog methods in linkedom.
No production dependency is added to the plugin or the offline editor.
