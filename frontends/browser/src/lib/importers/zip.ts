// A few kilobytes can unpack to gigabytes, so there is an end to it, the same
// as in the Android app (:core:importer LoopZip.kt).
const MAX_UNPACKED = 50 * 1024 * 1024;
// Loop's archive has two files for each habit, and an account can hold 1,024.
const MAX_ENTRIES = 4096;

/** Unpacks [data], or gives null as soon as more than [room] bytes come out. */
async function inflateRaw(
  data: Uint8Array,
  room: number,
): Promise<Uint8Array | null> {
  const reader = new Blob([data as BlobPart])
    .stream()
    .pipeThrough(new DecompressionStream("deflate-raw"))
    .getReader();
  const parts: Uint8Array[] = [];
  let size = 0;
  for (;;) {
    const { done, value } = await reader.read();
    if (done) break;
    size += value.length;
    if (size > room) {
      reader.cancel().catch(() => {});
      return null;
    }
    parts.push(value);
  }
  const whole = new Uint8Array(size);
  let at = 0;
  for (const part of parts) {
    whole.set(part, at);
    at += part.length;
  }
  return whole;
}

/**
 * Minimal browser ZIP reader supporting stored (0) and deflate (8) entries.
 * Of the names in the archive, only those [pick] gives back are unpacked.
 */
export async function readZipEntries(
  bytes: Uint8Array,
  pick: (names: string[]) => string[] = (names) => names,
): Promise<Map<string, Uint8Array>> {
  const view = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength);
  let eocd = -1;
  for (let i = bytes.length - 22; i >= 0; i--) {
    if (view.getUint32(i, true) === 0x06054b50) {
      eocd = i;
      break;
    }
  }
  if (eocd < 0) {
    throw new Error("This is not a valid ZIP archive.");
  }

  const cdCount = view.getUint16(eocd + 10, true);
  if (cdCount > MAX_ENTRIES) {
    throw new Error("This ZIP archive holds too many files.");
  }
  let offset = view.getUint32(eocd + 16, true);
  const decoder = new TextDecoder();
  const files = new Map<string, { method: number; raw: Uint8Array }>();

  for (let n = 0; n < cdCount; n++) {
    if (
      offset + 46 > bytes.length ||
      view.getUint32(offset, true) !== 0x02014b50
    ) {
      break;
    }
    const method = view.getUint16(offset + 10, true);
    const compSize = view.getUint32(offset + 20, true);
    const nameLen = view.getUint16(offset + 28, true);
    const extraLen = view.getUint16(offset + 30, true);
    const commentLen = view.getUint16(offset + 32, true);
    const localOffset = view.getUint32(offset + 42, true);
    const name = decoder.decode(
      bytes.subarray(offset + 46, offset + 46 + nameLen),
    );
    offset += 46 + nameLen + extraLen + commentLen;

    if (name.endsWith("/") || (method !== 0 && method !== 8)) continue;
    if (
      localOffset + 30 > bytes.length ||
      view.getUint32(localOffset, true) !== 0x04034b50
    ) {
      continue;
    }
    const lNameLen = view.getUint16(localOffset + 26, true);
    const lExtraLen = view.getUint16(localOffset + 28, true);
    const dataStart = localOffset + 30 + lNameLen + lExtraLen;
    files.set(name, {
      method,
      raw: bytes.subarray(dataStart, dataStart + compSize),
    });
  }

  const out = new Map<string, Uint8Array>();
  let room = MAX_UNPACKED;
  for (const name of pick([...files.keys()])) {
    const { method, raw } = files.get(name)!;
    let data: Uint8Array | null;
    try {
      data = method === 0 ? raw : await inflateRaw(raw, room);
    } catch {
      throw new Error("This ZIP archive is damaged and can't be read.");
    }
    if (data === null || data.length > room) {
      throw new Error("This ZIP archive is too large to import.");
    }
    room -= data.length;
    out.set(name, data);
  }
  return out;
}
