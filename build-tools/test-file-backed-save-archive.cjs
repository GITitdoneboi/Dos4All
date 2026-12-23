const assert = require('node:assert/strict');
const path = require('node:path');

const runtimePath = process.argv[2];
if (!runtimePath) {
  throw new Error('Usage: node test-file-backed-save-archive.cjs <wlibzip.js>');
}

function archiveNames(bytes) {
  const view = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength);
  const minOffset = Math.max(0, bytes.length - 22 - 0xffff);
  let endRecord = -1;
  for (let offset = bytes.length - 22; offset >= minOffset; offset--) {
    if (view.getUint32(offset, true) === 0x06054b50) {
      endRecord = offset;
      break;
    }
  }
  assert.notEqual(endRecord, -1, 'ZIP end-of-central-directory record is missing');

  const entryCount = view.getUint16(endRecord + 10, true);
  let offset = view.getUint32(endRecord + 16, true);
  const decoder = new TextDecoder('utf-8');
  const names = [];
  for (let index = 0; index < entryCount; index++) {
    assert.equal(view.getUint32(offset, true), 0x02014b50, 'Invalid ZIP central directory entry');
    const nameLength = view.getUint16(offset + 28, true);
    const extraLength = view.getUint16(offset + 30, true);
    const commentLength = view.getUint16(offset + 32, true);
    names.push(decoder.decode(bytes.subarray(offset + 46, offset + 46 + nameLength)));
    offset += 46 + nameLength + extraLength + commentLength;
  }
  return names;
}

(async () => {
  const createModule = require(path.resolve(runtimePath));
  const module = await createModule({ noInitialRun: true });
  module.FS.mkdirTree('/home/web_user/.dos4all-large/0');
  module.FS.mkdir('/home/web_user/CD');
  module.FS.chdir('/home/web_user');

  // Simulate the WORKERFS backing directory and the visible CUE/BIN path.
  const image = new Uint8Array(4 * 1024 * 1024);
  for (let index = 0; index < image.length; index++) image[index] = index & 0xff;
  module.FS.writeFile('.dos4all-large/0/large-0000.bin', image);
  module.FS.symlink('/home/web_user/.dos4all-large/0/large-0000.bin', 'CD/IMAGE.BIN');
  module.FS.writeFile('SAVE.DAT', new TextEncoder().encode('mutable game save data'));

  const linkStat = module.FS.lstat('CD/IMAGE.BIN');
  const linkTarget = module.FS.readlink('CD/IMAGE.BIN');
  assert.ok(module.FS.isLink(linkStat.mode), 'Synthetic original image path is not a symlink');
  assert.ok(linkTarget.includes('/.dos4all-large/'), 'Synthetic image symlink does not target the private mount');

  for (const [label, changedAfterMs] of [
    ['full', 0],
    ['incremental', Date.now() - 5000],
  ]) {
    const pointer = module._zip_from_fs(changedAfterMs);
    assert.ok(pointer, `${label} save packer did not return an archive`);
    const length = module.HEAPU32[pointer >>> 2];
    const archive = Buffer.from(module.HEAPU8.slice(pointer + 4, pointer + 4 + length));
    module._free(pointer);

    const names = archiveNames(archive);
    assert.ok(names.includes('SAVE.DAT'), `${label} archive lost the writable game save`);
    assert.ok(!names.some(name => name === '.dos4all-large' || name.startsWith('.dos4all-large/')),
      `${label} archive contains the private WORKERFS backing tree`);
    assert.ok(!names.includes('CD/IMAGE.BIN'), `${label} archive follows the original image symlink`);
    assert.ok(archive.length < 256 * 1024,
      `${label} archive is unexpectedly large (${archive.length} bytes); mounted image data may have been copied`);
  }

  console.log('PASS: full and incremental save archives omit WORKERFS image data and retain writable save files');
})().catch(error => {
  console.error(error);
  process.exitCode = 1;
});