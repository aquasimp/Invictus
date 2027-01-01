// The parent sends JSON, never a command. No Node APIs or host callbacks are bound in the guest.
import { newQuickJSWASMModuleFromVariant } from 'quickjs-emscripten-core';
import variant from '@jitl/quickjs-singlefile-cjs-release-sync';

async function main() {
  let raw = '';
  process.stdin.setEncoding('utf8');
  for await (const chunk of process.stdin) raw += chunk;
  const { source, inputs } = JSON.parse(raw);
  const engine = await newQuickJSWASMModuleFromVariant(variant);
  const results = [];
  for (const input of inputs) {
    const vm = engine.newContext();
    const deadline = Date.now() + 180;
    vm.runtime.setInterruptHandler(() => Date.now() > deadline);
    vm.runtime.setMemoryLimit(8 * 1024 * 1024);
    vm.runtime.setMaxStackSize(256 * 1024);
    try {
      const result = vm.evalCode(
        '"use strict";\n' + source + '\n;solve(' + JSON.stringify(input) + ');',
        'solution.js',
      );
      if (result.error) {
        result.error.dispose();
        results.push({
          error:
            Date.now() >= deadline ? 'Time limit exceeded' : 'Check your syntax, function name or memory use.',
        });
      } else {
        const v = result.value;
        const t = vm.typeof(v);
        const answer = t === 'number' ? vm.getNumber(v) : null;
        v.dispose();
        results.push(
          Number.isSafeInteger(answer) ? { answer } : { error: 'Return a safe integer from solve(input).' },
        );
      }
    } finally {
      vm.dispose();
    }
  }
  process.stdout.write(JSON.stringify(results));
}
main().catch(() => {
  process.exitCode = 1;
});
