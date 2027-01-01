import { copyFile } from 'node:fs/promises';

// This license file includes the interpreter and its WebAssembly binding.
await copyFile(
  'node_modules/@jitl/quickjs-singlefile-cjs-release-sync/LICENSE',
  '../target/classes/sandbox/LICENSE',
);
