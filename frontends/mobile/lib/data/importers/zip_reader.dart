/// Minimal zero-dependency ZIP reader for Loop Habit Tracker `.zip` exports.
library;

import 'dart:io';
import 'dart:typed_data';

/// Reads stored (0) and deflate (8) entries from [bytes].
Map<String, Uint8List> readZipEntries(Uint8List bytes) {
  final data = ByteData.sublistView(bytes);
  var eocd = -1;
  final minSearch = bytes.length - 65557 < 0 ? 0 : bytes.length - 65557;
  for (var i = bytes.length - 22; i >= minSearch; i--) {
    if (data.getUint32(i, Endian.little) == 0x06054b50) {
      eocd = i;
      break;
    }
  }
  if (eocd == -1) {
    throw const FormatException('Not a valid ZIP archive.');
  }

  final cdCount = data.getUint16(eocd + 10, Endian.little);
  var offset = data.getUint32(eocd + 16, Endian.little);
  final out = <String, Uint8List>{};
  final rawDeflate = ZLibCodec(raw: true);

  for (var i = 0; i < cdCount; i++) {
    if (offset + 46 > bytes.length ||
        data.getUint32(offset, Endian.little) != 0x02014b50) {
      break;
    }
    final method = data.getUint16(offset + 10, Endian.little);
    final compSize = data.getUint32(offset + 20, Endian.little);
    final nameLen = data.getUint16(offset + 28, Endian.little);
    final extraLen = data.getUint16(offset + 30, Endian.little);
    final commentLen = data.getUint16(offset + 32, Endian.little);
    final localOffset = data.getUint32(offset + 42, Endian.little);
    final name = String.fromCharCodes(
      bytes.sublist(offset + 46, offset + 46 + nameLen),
    );
    offset += 46 + nameLen + extraLen + commentLen;

    if (name.endsWith('/')) continue;
    if (localOffset + 30 > bytes.length ||
        data.getUint32(localOffset, Endian.little) != 0x04034b50) {
      continue;
    }
    final lNameLen = data.getUint16(localOffset + 26, Endian.little);
    final lExtraLen = data.getUint16(localOffset + 28, Endian.little);
    final dataStart = localOffset + 30 + lNameLen + lExtraLen;
    if (dataStart + compSize > bytes.length) continue;
    final raw = bytes.sublist(dataStart, dataStart + compSize);
    if (method == 0) {
      out[name] = raw;
    } else if (method == 8) {
      out[name] = Uint8List.fromList(rawDeflate.decode(raw));
    }
  }
  return out;
}
