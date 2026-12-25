#!/usr/bin/env node
/**
 * Zero-dependency BTSnoop HCI & Android Bugreport (.zip) BLE/ATT analyzer
 * tailored for TVS SmartXonnect (2026 TVS Ronin Mid).
 *
 * Usage:
 *   node tools/parse-btsnoop.mjs captures/bugreport.zip
 *   node tools/parse-btsnoop.mjs captures/btsnoop_hci.log --out docs/RONIN_2026_PROTOCOL.md
 */

import fs from "node:fs";
import path from "node:path";
import zlib from "node:zlib";

const BTSNOOP_MAGIC = Buffer.from("6274736e6f6f7000", "hex"); // "btsnoop\0"
const BTSNOOP_EPOCH_DELTA_US = 0x00dcddb30f2f8000n; // 0000-01-01 to 1970-01-01 in microseconds

export function formatUuid(buf) {
  if (buf.length === 2) {
    return `0x${buf.readUInt16LE(0).toString(16).padStart(4, "0")}`;
  }
  if (buf.length === 16) {
    const rev = Buffer.from(buf).reverse();
    const hex = rev.toString("hex");
    return `${hex.slice(0, 8)}-${hex.slice(8, 12)}-${hex.slice(12, 16)}-${hex.slice(16, 20)}-${hex.slice(20)}`;
  }
  return buf.toString("hex");
}

export function toHex(buf) {
  return Array.from(buf, (b) => b.toString(16).padStart(2, "0")).join(" ");
}

export function toAscii(buf) {
  return Array.from(buf, (b) => (b >= 0x20 && b <= 0x7e ? String.fromCharCode(b) : ".")).join("");
}

export function xorPayload(buf, key = 0xeb) {
  if (buf.length < 4) return Buffer.alloc(0);
  const end = buf.length === 20 && buf[19] === 0xff ? 19 : buf.length;
  const out = Buffer.from(buf);
  for (let i = 2; i < end; i++) {
    out[i] = out[i] ^ key;
  }
  return out;
}

/**
 * Minimal pure-Node ZIP extractor: reads only matching entries without
 * unpacking giant Android bugreport archives to disk.
 */
export function extractMatchingZipEntries(zipBuf, matcher) {
  // Locate End of Central Directory (0x06054b50) searching backwards from EOF
  const maxSearch = Math.min(zipBuf.length, 65557);
  let eocdOffset = -1;
  for (let i = zipBuf.length - 22; i >= zipBuf.length - maxSearch; i--) {
    if (zipBuf.readUInt32LE(i) === 0x06054b50) {
      eocdOffset = i;
      break;
    }
  }
  if (eocdOffset === -1) {
    throw new Error("Invalid ZIP file: End of Central Directory signature not found.");
  }

  let cdSize = zipBuf.readUInt32LE(eocdOffset + 12);
  let cdOffset = zipBuf.readUInt32LE(eocdOffset + 16);
  let totalEntries = zipBuf.readUInt16LE(eocdOffset + 10);

  // Basic ZIP64 EOCD locator fallback if fields are saturated
  if (cdOffset === 0xffffffff || totalEntries === 0xffff) {
    const locOffset = eocdOffset - 20;
    if (locOffset >= 0 && zipBuf.readUInt32LE(locOffset) === 0x07064b50) {
      const zip64EocdOffset = Number(zipBuf.readBigUInt64LE(locOffset + 8));
      if (zipBuf.readUInt32LE(zip64EocdOffset) === 0x06064b50) {
        totalEntries = Number(zipBuf.readBigUInt64LE(zip64EocdOffset + 32));
        cdSize = Number(zipBuf.readBigUInt64LE(zip64EocdOffset + 40));
        cdOffset = Number(zipBuf.readBigUInt64LE(zip64EocdOffset + 48));
      }
    }
  }

  const results = [];
  let cursor = cdOffset;
  const cdEnd = cdOffset + cdSize;

  for (let idx = 0; idx < totalEntries && cursor + 46 <= cdEnd; idx++) {
    if (zipBuf.readUInt32LE(cursor) !== 0x02014b50) break;
    const method = zipBuf.readUInt16LE(cursor + 10);
    let compSize = zipBuf.readUInt32LE(cursor + 20);
    let uncompSize = zipBuf.readUInt32LE(cursor + 24);
    const nameLen = zipBuf.readUInt16LE(cursor + 28);
    const extraLen = zipBuf.readUInt16LE(cursor + 30);
    const commentLen = zipBuf.readUInt16LE(cursor + 32);
    let localHeaderOffset = zipBuf.readUInt32LE(cursor + 42);

    const name = zipBuf.toString("utf8", cursor + 46, cursor + 46 + nameLen);

    // Handle ZIP64 extra field if needed
    if (compSize === 0xffffffff || uncompSize === 0xffffffff || localHeaderOffset === 0xffffffff) {
      let ex = cursor + 46 + nameLen;
      const exEnd = ex + extraLen;
      while (ex + 4 <= exEnd) {
        const headerId = zipBuf.readUInt16LE(ex);
        const dataSize = zipBuf.readUInt16LE(ex + 2);
        if (headerId === 0x0001) {
          let p = ex + 4;
          if (uncompSize === 0xffffffff) {
            uncompSize = Number(zipBuf.readBigUInt64LE(p));
            p += 8;
          }
          if (compSize === 0xffffffff) {
            compSize = Number(zipBuf.readBigUInt64LE(p));
            p += 8;
          }
          if (localHeaderOffset === 0xffffffff) {
            localHeaderOffset = Number(zipBuf.readBigUInt64LE(p));
          }
          break;
        }
        ex += 4 + dataSize;
      }
    }

    cursor += 46 + nameLen + extraLen + commentLen;

    if (!matcher(name)) continue;

    if (zipBuf.readUInt32LE(localHeaderOffset) !== 0x04034b50) continue;
    const localNameLen = zipBuf.readUInt16LE(localHeaderOffset + 26);
    const localExtraLen = zipBuf.readUInt16LE(localHeaderOffset + 28);
    const dataStart = localHeaderOffset + 30 + localNameLen + localExtraLen;
    const compressed = zipBuf.subarray(dataStart, dataStart + compSize);

    let data;
    if (method === 0) {
      data = Buffer.from(compressed);
    } else if (method === 8) {
      data = zlib.inflateRawSync(compressed);
    } else {
      continue;
    }

    results.push({ name, data });
  }

  return results;
}

function parseAdvNames(adData) {
  const names = [];
  let i = 0;
  while (i + 1 < adData.length) {
    const len = adData[i];
    if (len === 0 || i + 1 + len > adData.length) break;
    const type = adData[i + 1];
    if (type === 0x08 || type === 0x09) {
      names.push(adData.subarray(i + 2, i + 1 + len).toString("utf8").replace(/\0/g, ""));
    }
    i += 1 + len;
  }
  return names;
}

/**
 * Parse a raw BTSnoop v1 buffer and return structured GATT / SmartXonnect summary.
 */
export function parseBtsnoopBuffer(buf) {
  if (buf.length < 16 || !buf.subarray(0, 8).equals(BTSNOOP_MAGIC)) {
    throw new Error("Not a valid BTSnoop file (missing 'btsnoop\\0' header).");
  }

  const version = buf.readUInt32BE(8);
  const datalink = buf.readUInt32BE(12);
  let offset = 16;

  const services = new Map(); // startHandle -> { startHandle, endHandle, uuid }
  const characteristics = new Map(); // valueHandle -> { declHandle, props, valueHandle, uuid }
  const advertisedNames = new Set();
  const attEvents = [];
  const mtuEvents = [];
  const reassembly = new Map(); // `${dir}:${connHandle}` -> { expectedLen, cid, chunks[] }

  let recordCount = 0;

  while (offset + 24 <= buf.length) {
    const incLen = buf.readUInt32BE(offset + 4);
    const flags = buf.readUInt32BE(offset + 8);
    const tsUs = buf.readBigInt64BE(offset + 16);
    offset += 24;

    if (offset + incLen > buf.length) break;
    const pkt = buf.subarray(offset, offset + incLen);
    offset += incLen;
    recordCount++;

    const isRx = (flags & 0x01) !== 0;
    const direction = isRx ? "RX" : "TX";
    const unixMs = Number((tsUs - BTSNOOP_EPOCH_DELTA_US) / 1000n);
    const timestamp = Number.isFinite(unixMs) && unixMs > 946684800000
      ? new Date(unixMs).toISOString()
      : `rec#${recordCount}`;

    if (pkt.length < 2) continue;

    // H4 packet type (datalink 1002); if 1001, infer from flags bit1
    let h4Type;
    let payload;
    if (datalink === 1002) {
      h4Type = pkt[0];
      payload = pkt.subarray(1);
    } else {
      h4Type = (flags & 0x02) !== 0 ? (isRx ? 0x04 : 0x01) : 0x02;
      payload = pkt;
    }

    // HCI Event (0x04) -> LE Meta Event (0x3E) -> Advertising Report (0x02)
    if (h4Type === 0x04 && payload.length >= 4 && payload[0] === 0x3e) {
      const subevent = payload[2];
      if (subevent === 0x02 && payload.length > 14) {
        const numReports = payload[3];
        let p = 4;
        for (let r = 0; r < numReports && p + 10 <= payload.length; r++) {
          const dataLen = payload[p + 8];
          const adStart = p + 9;
          if (adStart + dataLen > payload.length) break;
          for (const name of parseAdvNames(payload.subarray(adStart, adStart + dataLen))) {
            if (name.trim()) advertisedNames.add(name.trim());
          }
          p = adStart + dataLen + 1; // +1 RSSI
        }
      }
      continue;
    }

    // ACL Data (0x02)
    if (h4Type !== 0x02 || payload.length < 4) continue;

    const handleAndFlags = payload.readUInt16LE(0);
    const connHandle = handleAndFlags & 0x0fff;
    const pbFlag = (handleAndFlags >> 12) & 0x03;
    const aclLen = payload.readUInt16LE(2);
    const aclData = payload.subarray(4, 4 + aclLen);
    const key = `${direction}:${connHandle}`;

    let l2capCid = 0;
    let l2capBody = null;

    if (pbFlag === 0x00 || pbFlag === 0x02) {
      if (aclData.length < 4) continue;
      const expectedLen = aclData.readUInt16LE(0);
      l2capCid = aclData.readUInt16LE(2);
      const body = aclData.subarray(4);
      if (body.length >= expectedLen) {
        l2capBody = body.subarray(0, expectedLen);
        reassembly.delete(key);
      } else {
        reassembly.set(key, { expectedLen, cid: l2capCid, chunks: [body], total: body.length });
      }
    } else if (pbFlag === 0x01) {
      const st = reassembly.get(key);
      if (!st) continue;
      st.chunks.push(aclData);
      st.total += aclData.length;
      if (st.total >= st.expectedLen) {
        l2capCid = st.cid;
        l2capBody = Buffer.concat(st.chunks).subarray(0, st.expectedLen);
        reassembly.delete(key);
      }
    }

    // ATT Protocol lives on L2CAP CID 0x0004
    if (!l2capBody || l2capCid !== 0x0004 || l2capBody.length < 1) continue;

    const opcode = l2capBody[0];

    // Exchange MTU Request/Response
    if ((opcode === 0x02 || opcode === 0x03) && l2capBody.length >= 3) {
      mtuEvents.push({
        timestamp,
        direction,
        kind: opcode === 0x02 ? "MTU_REQ" : "MTU_RSP",
        mtu: l2capBody.readUInt16LE(1),
      });
      continue;
    }

    // Read By Group Type Response -> Primary Services
    if (opcode === 0x11 && l2capBody.length >= 2) {
      const entryLen = l2capBody[1];
      if (entryLen === 6 || entryLen === 20) {
        for (let p = 2; p + entryLen <= l2capBody.length; p += entryLen) {
          const startHandle = l2capBody.readUInt16LE(p);
          const endHandle = l2capBody.readUInt16LE(p + 2);
          const uuid = formatUuid(l2capBody.subarray(p + 4, p + entryLen));
          services.set(startHandle, { startHandle, endHandle, uuid });
        }
      }
      continue;
    }

    // Read By Type Response -> Characteristic Declarations
    if (opcode === 0x09 && l2capBody.length >= 2) {
      const entryLen = l2capBody[1];
      if (entryLen === 7 || entryLen === 21) {
        for (let p = 2; p + entryLen <= l2capBody.length; p += entryLen) {
          const declHandle = l2capBody.readUInt16LE(p);
          const props = l2capBody[p + 2];
          const valueHandle = l2capBody.readUInt16LE(p + 3);
          const uuid = formatUuid(l2capBody.subarray(p + 5, p + entryLen));
          characteristics.set(valueHandle, { declHandle, props, valueHandle, uuid });
        }
      }
      continue;
    }

    // Write Request (0x12), Write Command (0x52), Notification (0x1B), Indication (0x1D)
    if (
      (opcode === 0x12 || opcode === 0x52 || opcode === 0x1b || opcode === 0x1d) &&
      l2capBody.length >= 3
    ) {
      const handle = l2capBody.readUInt16LE(1);
      const value = Buffer.from(l2capBody.subarray(3));
      const opName =
        opcode === 0x12
          ? "WRITE_REQ"
          : opcode === 0x52
            ? "WRITE_CMD"
            : opcode === 0x1b
              ? "NOTIFY"
              : "INDICATE";
      attEvents.push({ timestamp, direction, opName, handle, value });
    }
  }

  return {
    version,
    datalink,
    recordCount,
    advertisedNames: [...advertisedNames].sort(),
    services: [...services.values()].sort((a, b) => a.startHandle - b.startHandle),
    characteristics: [...characteristics.values()].sort((a, b) => a.valueHandle - b.valueHandle),
    mtuEvents,
    attEvents,
  };
}

export function summarizeFrames(parsed) {
  const charByHandle = new Map(parsed.characteristics.map((c) => [c.valueHandle, c]));
  const groups = new Map();

  for (const ev of parsed.attEvents) {
    const hdr = ev.value.length >= 2 ? ev.value.subarray(0, 2).toString("hex") : ev.value.toString("hex");
    const key = `${ev.direction}|${ev.opName}|0x${ev.handle.toString(16).padStart(4, "0")}|${hdr}|len=${ev.value.length}`;
    let g = groups.get(key);
    if (!g) {
      const ch = charByHandle.get(ev.handle);
      g = {
        direction: ev.direction,
        opName: ev.opName,
        handle: ev.handle,
        uuid: ch ? ch.uuid : "unknown",
        header: hdr,
        length: ev.value.length,
        count: 0,
        samples: [],
      };
      groups.set(key, g);
    }
    g.count++;
    if (g.samples.length < 3) {
      g.samples.push(ev.value);
    }
  }

  return [...groups.values()].sort((a, b) => b.count - a.count);
}

export function renderMarkdownReport(sourceLabel, parsed) {
  const lines = [];
  const groups = summarizeFrames(parsed);

  lines.push(`# 2026 TVS Ronin Mid — Captured BLE Protocol Report`);
  lines.push("");
  lines.push(`- **Source:** \`${path.basename(sourceLabel)}\``);
  lines.push(`- **BTSnoop records parsed:** ${parsed.recordCount} (v${parsed.version}, datalink ${parsed.datalink})`);
  lines.push(`- **ATT Write/Notify frames:** ${parsed.attEvents.length}`);
  if (parsed.mtuEvents.length > 0) {
    const maxMtu = Math.max(...parsed.mtuEvents.map((m) => m.mtu));
    lines.push(`- **Observed MTU:** ${maxMtu} bytes`);
  }
  lines.push("");

  const tvsNames = parsed.advertisedNames.filter((n) => /tvs|ronin|smart/i.test(n));
  lines.push("## 1. Advertised BLE Device Names");
  if (tvsNames.length > 0) {
    lines.push(`- **TVS-matching names:** ${tvsNames.map((n) => `\`${n}\``).join(", ")}`);
  }
  if (parsed.advertisedNames.length > 0) {
    lines.push(`- **All nearby names (${parsed.advertisedNames.length}):** ${parsed.advertisedNames.slice(0, 20).map((n) => `\`${n}\``).join(", ")}`);
  } else {
    lines.push("- *None captured in this log (device was likely already connected before logging started).*");
  }
  lines.push("");

  lines.push("## 2. Discovered GATT Services & Characteristics");
  if (parsed.services.length === 0 && parsed.characteristics.length === 0) {
    lines.push("- *No GATT discovery packets in capture (Android may have used cached GATT handles — reconnect fresh if needed).*");
  } else {
    if (parsed.services.length > 0) {
      lines.push("| Start Handle | End Handle | Service UUID |");
      lines.push("| :--- | :--- | :--- |");
      for (const s of parsed.services) {
        lines.push(`| \`0x${s.startHandle.toString(16).padStart(4, "0")}\` | \`0x${s.endHandle.toString(16).padStart(4, "0")}\` | \`${s.uuid}\` |`);
      }
      lines.push("");
    }
    if (parsed.characteristics.length > 0) {
      lines.push("| Value Handle | Properties | Characteristic UUID |");
      lines.push("| :--- | :--- | :--- |");
      for (const c of parsed.characteristics) {
        lines.push(`| \`0x${c.valueHandle.toString(16).padStart(4, "0")}\` | \`0x${c.props.toString(16).padStart(2, "0")}\` | \`${c.uuid}\` |`);
      }
    }
  }
  lines.push("");

  lines.push("## 3. Unique Frame Groups (TX & RX)");
  if (groups.length === 0) {
    lines.push("- *No ATT write/notify frames found.*");
  } else {
    lines.push("| Dir | Op | Handle (UUID) | Header | Len | Count | Sample Hex | Raw ASCII | XOR `0xEB` ASCII |");
    lines.push("| :--- | :--- | :--- | :--- | ---: | ---: | :--- | :--- | :--- |");
    for (const g of groups) {
      const sample = g.samples[0];
      const xorSample = xorPayload(sample, 0xeb);
      const handleStr = `\`0x${g.handle.toString(16).padStart(4, "0")}\` (${g.uuid})`;
      lines.push(
        `| ${g.direction} | ${g.opName} | ${handleStr} | \`${g.header}\` | ${g.length} | ${g.count} | \`${toHex(sample)}\` | \`${toAscii(sample).replace(/\|/g, "\\|")}\` | \`${toAscii(xorSample).replace(/\|/g, "\\|")}\` |`
      );
    }
  }
  lines.push("");
  lines.push("---");
  lines.push("*Generated by `tools/parse-btsnoop.mjs`. Review and redact any personal contact names or street names before committing.*");
  return lines.join("\n");
}

function main() {
  const args = process.argv.slice(2);
  if (args.length === 0 || args.includes("--help") || args.includes("-h")) {
    console.log("Usage: node tools/parse-btsnoop.mjs <bugreport.zip | btsnoop_hci.log> [--out docs/RONIN_2026_PROTOCOL.md]");
    process.exit(0);
  }

  const inputPath = args[0];
  const outIdx = args.indexOf("--out");
  const outPath = outIdx !== -1 ? args[outIdx + 1] : null;

  const rawBuf = fs.readFileSync(inputPath);
  let snoopBuf = rawBuf;
  let sourceLabel = inputPath;

  // Detect ZIP magic PK\x03\x04
  if (rawBuf.length >= 4 && rawBuf[0] === 0x50 && rawBuf[1] === 0x4b && rawBuf[2] === 0x03 && rawBuf[3] === 0x04) {
    const entries = extractMatchingZipEntries(rawBuf, (name) => /btsnoop/i.test(name));
    if (entries.length === 0) {
      console.error("No btsnoop_hci.log entry found inside ZIP. Make sure 'Enable Bluetooth HCI snoop log' was enabled before capturing.");
      process.exit(1);
    }
    // Prefer the largest valid btsnoop log
    const valid = entries
      .filter((e) => e.data.length >= 16 && e.data.subarray(0, 8).equals(BTSNOOP_MAGIC))
      .sort((a, b) => b.data.length - a.data.length);
    if (valid.length === 0) {
      console.error("Found matching filename(s) in ZIP, but none had a valid BTSnoop header.");
      process.exit(1);
    }
    snoopBuf = valid[0].data;
    sourceLabel = `${inputPath}::${valid[0].name}`;
    console.log(`Extracted ${valid[0].name} (${snoopBuf.length} bytes) from ZIP.`);
  }

  const parsed = parseBtsnoopBuffer(snoopBuf);
  const report = renderMarkdownReport(sourceLabel, parsed);

  if (outPath) {
    fs.mkdirSync(path.dirname(outPath), { recursive: true });
    fs.writeFileSync(outPath, report, "utf8");
    console.log(`Wrote protocol report to ${outPath}`);
  } else {
    console.log(report);
  }
}

if (process.argv[1] && path.basename(process.argv[1]) === "parse-btsnoop.mjs") {
  main();
}
