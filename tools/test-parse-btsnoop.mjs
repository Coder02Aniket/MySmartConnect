import assert from "node:assert/strict";
import {
  parseBtsnoopBuffer,
  summarizeFrames,
  renderMarkdownReport,
  xorPayload,
  extractMatchingZipEntries,
} from "./parse-btsnoop.mjs";

function makeRecord(flags, h4Payload) {
  const recHeader = Buffer.alloc(24);
  recHeader.writeUInt32BE(h4Payload.length, 0);
  recHeader.writeUInt32BE(h4Payload.length, 4);
  recHeader.writeUInt32BE(flags, 8);
  recHeader.writeUInt32BE(0, 12);
  recHeader.writeBigInt64BE(0x00dcddb30f2f8000n + 1700000000000000n, 16);
  return Buffer.concat([recHeader, h4Payload]);
}

function makeAclAtt(connHandle, attPdu) {
  const l2cap = Buffer.alloc(4 + attPdu.length);
  l2cap.writeUInt16LE(attPdu.length, 0);
  l2cap.writeUInt16LE(0x0004, 2); // ATT CID
  attPdu.copy(l2cap, 4);

  const acl = Buffer.alloc(5 + l2cap.length);
  acl[0] = 0x02; // H4 ACL
  acl.writeUInt16LE((0x02 << 12) | connHandle, 1); // PB=2 (first auto-flushable)
  acl.writeUInt16LE(l2cap.length, 3);
  l2cap.copy(acl, 5);
  return acl;
}

// Build synthetic BTSnoop buffer with TVS GATT discovery + 20-byte XOR nav write + RX notify
const fileHeader = Buffer.alloc(16);
Buffer.from("6274736e6f6f7000", "hex").copy(fileHeader, 0);
fileHeader.writeUInt32BE(1, 8);
fileHeader.writeUInt32BE(1002, 12); // H4

// Primary service discovery: TVSMVGSASBENTORQ (5456534d-5647-5341-5342-454e544f5251)
const svcUuidLE = Buffer.from("5456534d564753415342454e544f5251", "hex").reverse();
const svcPdu = Buffer.alloc(2 + 20);
svcPdu[0] = 0x11;
svcPdu[1] = 20;
svcPdu.writeUInt16LE(0x0010, 2);
svcPdu.writeUInt16LE(0x001f, 4);
svcUuidLE.copy(svcPdu, 6);

// Characteristic declaration: 0x5352 at value handle 0x0012
const charPdu = Buffer.alloc(2 + 7);
charPdu[0] = 0x09;
charPdu[1] = 7;
charPdu.writeUInt16LE(0x0011, 2);
charPdu[4] = 0x0c; // WRITE | WRITE_NO_RESP
charPdu.writeUInt16LE(0x0012, 5);
charPdu.writeUInt16LE(0x5352, 7);

// Outbound 20-byte text frame (5B 4F) XORed with 0xEB containing "MG ROAD"
const plainNav = Buffer.alloc(20, 0x20);
plainNav[0] = 0x5b;
plainNav[1] = 0x4f;
Buffer.from("MG ROAD").copy(plainNav, 2);
plainNav[19] = 0xff;
const obfuscatedNav = xorPayload(plainNav, 0xeb);

const writeCmd = Buffer.alloc(3 + 20);
writeCmd[0] = 0x52; // WRITE_CMD
writeCmd.writeUInt16LE(0x0012, 1);
obfuscatedNav.copy(writeCmd, 3);

// Inbound 20-byte notify frame on handle 0x0015
const notifyPdu = Buffer.alloc(3 + 20);
notifyPdu[0] = 0x1b; // NOTIFY
notifyPdu.writeUInt16LE(0x0015, 1);
notifyPdu[3] = 0x5a;
notifyPdu[4] = 0x11;
notifyPdu[22] = 0xff;

const btsnoop = Buffer.concat([
  fileHeader,
  makeRecord(0x01, makeAclAtt(0x0040, svcPdu)),
  makeRecord(0x01, makeAclAtt(0x0040, charPdu)),
  makeRecord(0x00, makeAclAtt(0x0040, writeCmd)),
  makeRecord(0x01, makeAclAtt(0x0040, notifyPdu)),
]);

const parsed = parseBtsnoopBuffer(btsnoop);
assert.equal(parsed.recordCount, 4);
assert.equal(parsed.services.length, 1);
assert.equal(parsed.services[0].uuid, "5456534d-5647-5341-5342-454e544f5251");
assert.equal(parsed.characteristics.length, 1);
assert.equal(parsed.characteristics[0].uuid, "0x5352");
assert.equal(parsed.attEvents.length, 2);

const groups = summarizeFrames(parsed);
assert.equal(groups.length, 2);

const md = renderMarkdownReport("synthetic.log", parsed);
assert.ok(md.includes("5456534d-5647-5341-5342-454e544f5251"));
assert.ok(md.includes("MG ROAD"));

// Verify stored-ZIP extraction path (Android bugreport archive layout)
function buildStoredZip(name, data) {
  const nameBuf = Buffer.from(name, "utf8");
  const local = Buffer.alloc(30);
  local.writeUInt32LE(0x04034b50, 0);
  local.writeUInt16LE(20, 4);
  local.writeUInt32LE(data.length, 18);
  local.writeUInt32LE(data.length, 22);
  local.writeUInt16LE(nameBuf.length, 26);

  const cd = Buffer.alloc(46);
  cd.writeUInt32LE(0x02014b50, 0);
  cd.writeUInt16LE(20, 4);
  cd.writeUInt16LE(20, 6);
  cd.writeUInt32LE(data.length, 20);
  cd.writeUInt32LE(data.length, 24);
  cd.writeUInt16LE(nameBuf.length, 28);

  const cdOffset = local.length + nameBuf.length + data.length;
  const eocd = Buffer.alloc(22);
  eocd.writeUInt32LE(0x06054b50, 0);
  eocd.writeUInt16LE(1, 8);
  eocd.writeUInt16LE(1, 10);
  eocd.writeUInt32LE(cd.length + nameBuf.length, 12);
  eocd.writeUInt32LE(cdOffset, 16);
  return Buffer.concat([local, nameBuf, data, cd, nameBuf, eocd]);
}

const zip = buildStoredZip("FS/data/misc/bluetooth/logs/btsnoop_hci.log", btsnoop);
const entries = extractMatchingZipEntries(zip, (name) => /btsnoop/i.test(name));
assert.equal(entries.length, 1);
assert.equal(entries[0].name, "FS/data/misc/bluetooth/logs/btsnoop_hci.log");
assert.ok(entries[0].data.equals(btsnoop));

console.log("parse-btsnoop self-test PASSED.");
