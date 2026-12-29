const path = require('path');
const d = require(path.resolve(process.cwd(), process.argv[2] || 'docs/postman/Couzy-Drezz.postman_collection.json'));
let n = 0;
let bad = 0;
for (const f of d.item) {
  for (const i of f.item) {
    for (const e of i.event || []) {
      const s = e.script.exec.join('\n');
      try {
        new Function('pm', s);
      } catch (err) {
        console.log('BAD', i.name, err.message);
        bad++;
      }
      n++;
    }
  }
}
const s = JSON.stringify(d);
console.log('scripts checked', n, 'bad', bad);
console.log('long bearer?', /Bearer [A-Za-z0-9._-]{20,}/.test(s));
console.log('password values?', /"password"\s*:\s*"[^"{][^"]+"/i.test(s));
console.log('folders', d.item.map((f) => f.name + ':' + f.item.length).join(', '));
