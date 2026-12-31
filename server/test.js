#!/usr/bin/env node
"use strict";

// Tes otomatis server Dengar Bersama: node server/test.js
// Menyalakan live.js sendiri di PORT=8791 lalu menguji Protobuf (create/join/chat/antrean obrolan)
// dan klien JSON (Obrolan umum). Tidak butuh dependensi luar (WebSocket bawaan Node >= 22).

const { spawn } = require("child_process");
const path = require("path");
const assert = require("assert");

const PORT = 8791;
const CHAT_ROOM_GAP_MS = 1000;
// Token berbeda per klien supaya resolveUser mode dev memberi id berbeda (id diturunkan dari hash token).
const WS_URL = (token) => `ws://127.0.0.1:${PORT}/v1/live?token=${token}`;
const HEALTH = `http://127.0.0.1:${PORT}/health`;

// ---------- Protobuf kecil (cukup untuk envelope dan field string/varint server) ----------
function varint(n) {
    const out = [];
    let v = BigInt(n);
    do { let b = Number(v & 127n); v >>= 7n; if (v > 0n) b |= 128; out.push(b); } while (v > 0n);
    return Buffer.from(out);
}
class Writer {
    constructor() { this.parts = []; }
    push(b) { this.parts.push(b); return this; }
    vint(n, v) { if (v) this.push(varint(n * 8)).push(varint(v)); return this; }
    str(n, s) { if (s && String(s).length) { const b = Buffer.from(String(s), "utf8"); this.push(varint(n * 8 + 2)).push(varint(b.length)).push(b); } return this; }
    bytes(n, b) { this.push(varint(n * 8 + 2)).push(varint(b.length)).push(b); return this; }
    buf() { return Buffer.concat(this.parts); }
}
function envelope(type, payload = Buffer.alloc(0)) { return new Writer().str(1, type).bytes(2, payload).buf(); }
function readVarint(buf, cur) {
    let r = 0, s = 0;
    for (;;) {
        const b = buf[cur.i++];
        r += (b & 127) * 2 ** s;
        if (b < 128) return r;
        s += 7;
    }
}
function parseFields(buf) {
    const out = [];
    const cur = { i: 0 };
    while (cur.i < buf.length) {
        const tag = readVarint(buf, cur);
        const n = Math.floor(tag / 8), w = tag & 7;
        if (w === 0) out.push({ n, w, v: readVarint(buf, cur) });
        else if (w === 2) { const len = readVarint(buf, cur); out.push({ n, w, v: buf.subarray(cur.i, cur.i + len) }); cur.i += len; }
        else if (w === 5) { out.push({ n, w, v: buf.readFloatLE(cur.i) }); cur.i += 4; }
        else throw new Error("wire type tak didukung");
    }
    return out;
}
const field = (fs, n) => fs.find((x) => x.n === n);
const str = (fs, n) => { const f = field(fs, n); return f && f.w === 2 ? f.v.toString("utf8") : ""; };
const num = (fs, n) => { const f = field(fs, n); return f && f.w === 0 ? f.v : 0; };
const repeated = (fs, n) => fs.filter((x) => x.n === n && x.w === 2).map((x) => parseFields(x.v));
function decodeProto(data) {
    const env = parseFields(Buffer.from(data));
    return { type: str(env, 1), fields: parseFields(field(env, 2)?.v || Buffer.alloc(0)) };
}

// ---------- Klien WebSocket Protobuf ----------
class ProtoClient {
    constructor(name) {
        this.name = name;
        this.queue = [];
        this.waiters = [];
        this.ws = new WebSocket(WS_URL(`proto-${name}`));
        this.ws.binaryType = "arraybuffer";
        this.ws.onmessage = (e) => {
            if (typeof e.data === "string") return;
            this.queue.push(decodeProto(e.data));
            this.flush();
        };
    }
    open() {
        return new Promise((res, rej) => {
            this.ws.onopen = () => res();
            this.ws.onerror = () => rej(new Error(`${this.name}: WebSocket gagal`));
        });
    }
    send(type, payload = Buffer.alloc(0)) { this.ws.send(envelope(type, payload)); }
    flush() {
        for (const w of [...this.waiters]) {
            const i = this.queue.findIndex(w.match);
            if (i >= 0) {
                const [m] = this.queue.splice(i, 1);
                this.waiters.splice(this.waiters.indexOf(w), 1);
                w.resolve(m);
            }
        }
    }
    next(type, pred = () => true, ms = 2500) {
        const match = (m) => m.type === type && pred(m);
        const i = this.queue.findIndex(match);
        if (i >= 0) return Promise.resolve(this.queue.splice(i, 1)[0]);
        return new Promise((res, rej) => {
            const w = { match, resolve: res };
            this.waiters.push(w);
            setTimeout(() => {
                const k = this.waiters.indexOf(w);
                if (k >= 0) {
                    this.waiters.splice(k, 1);
                    rej(new Error(`${this.name}: timeout menunggu ${type}; ada: ${this.queue.map((m) => m.type).join(",")}`));
                }
            }, ms);
        });
    }
    async hello() {
        this.send("client_capabilities");
        return this.next("server_capabilities");
    }
    close() { try { this.ws.close(); } catch (_) {} }
}

class JsonClient {
    constructor() {
        this.msgs = [];
        this.ws = new WebSocket(WS_URL("json-web"));
        this.ws.onmessage = (e) => {
            try { this.msgs.push(JSON.parse(typeof e.data === "string" ? e.data : Buffer.from(e.data).toString("utf8"))); } catch (_) {}
        };
    }
    open() { return new Promise((res, rej) => { this.ws.onopen = () => res(); this.ws.onerror = () => rej(new Error("json ws gagal")); }); }
    send(obj) { this.ws.send(JSON.stringify(obj)); }
    async next(t, pred = () => true, ms = 2500) {
        const end = Date.now() + ms;
        for (;;) {
            const i = this.msgs.findIndex((m) => m.t === t && pred(m));
            if (i >= 0) return this.msgs.splice(i, 1)[0];
            if (Date.now() > end) throw new Error(`json: timeout menunggu ${t}; ada: ${this.msgs.map((m) => m.t).join(",")}`);
            await new Promise((r) => setTimeout(r, 20));
        }
    }
    close() { try { this.ws.close(); } catch (_) {} }
}

async function waitHealth() {
    for (let i = 0; i < 100; i++) {
        try {
            const res = await fetch(HEALTH);
            if (res.ok) return;
        } catch (_) {}
        await new Promise((r) => setTimeout(r, 100));
    }
    throw new Error("server tidak menjawab /health");
}

async function run() {
    const a = new ProtoClient("host");
    await a.open();
    await a.hello();
    a.send("create_room", new Writer().str(1, "Host").buf());
    const created = await a.next("room_created");
    const code = str(created.fields, 1);
    assert.equal(code.length, 8);
    assert.equal(str(created.fields, 3).length > 0, true);

    // 1. Obrolan ruang oleh host: teks dibersihkan jadi satu baris.
    a.send("chat_send", new Writer().str(1, "  halo   dunia\nbaris dua  ").str(3, "room").buf());
    const hostMsg = await a.next("chat_message");
    const hostMsgId = str(hostMsg.fields, 1);
    assert.equal(str(hostMsg.fields, 3), "Host");
    assert.equal(str(hostMsg.fields, 4), "halo dunia baris dua");
    assert.ok(num(hostMsg.fields, 5) > 0);

    // 2. Slow mode server di obrolan ruang.
    a.send("chat_send", new Writer().str(1, "terlalu cepat").str(3, "room").buf());
    const slowRoom = await a.next("error");
    assert.equal(str(slowRoom.fields, 1), "slow_mode");

    // 3. Obrolan umum (global) untuk tamu dan host.
    const b = new ProtoClient("guest");
    await b.open();
    await b.hello();
    b.send("chat_join", new Writer().str(1, "global").buf());
    const hist = await b.next("chat_history", (m) => str(m.fields, 1) === "global");
    assert.ok(str(hist.fields, 3).length > 0);
    assert.equal((await b.next("presence")).fields[0].v, 1);

    a.send("chat_join", new Writer().str(1, "global").buf());
    await a.next("chat_history", (m) => str(m.fields, 1) === "global");
    await b.next("presence", (m) => num(m.fields, 1) === 2);

    b.send("chat_send", new Writer().str(1, "hai umum").str(3, "global").buf());
    const g1 = await b.next("chat_message", (m) => str(m.fields, 4) === "hai umum");
    const globalMsgId = str(g1.fields, 1);
    assert.equal(str(g1.fields, 3), "guest");
    await a.next("chat_message", (m) => str(m.fields, 4) === "hai umum");

    // Penulis boleh menghapus pesannya di obrolan umum; pesan itu hilang untuk semua.
    b.send("chat_delete", new Writer().str(1, globalMsgId).str(2, "global").buf());
    await b.next("chat_deleted", (m) => str(m.fields, 1) === globalMsgId);
    await a.next("chat_deleted", (m) => str(m.fields, 1) === globalMsgId);

    // 4. Gabung ruang: host menyetujui, tamu menerima riwayat obrolan ruang dan antrean.
    b.send("join_room", new Writer().str(1, code).str(2, "Guest").buf());
    const jr = await a.next("join_request");
    const pendingId = str(jr.fields, 1);
    assert.equal(str(jr.fields, 2), "Guest");
    a.send("approve_join", new Writer().str(1, pendingId).buf());
    const ja = await b.next("join_approved");
    const guestId = str(ja.fields, 2);
    const roomHist = await b.next("chat_history", (m) => str(m.fields, 1) === "room");
    const histMsgs = repeated(roomHist.fields, 2);
    assert.equal(histMsgs.length, 1);
    assert.equal(str(histMsgs[0], 4), "halo dunia baris dua");
    await a.next("user_joined");

    // 5. Tamu menulis di obrolan ruang; host dan tamu sama-sama menerima.
    b.send("chat_send", new Writer().str(1, "dari tamu").str(3, "room").buf());
    const guestMsg = await b.next("chat_message", (m) => str(m.fields, 4) === "dari tamu");
    const guestMsgId = str(guestMsg.fields, 1);
    assert.equal(str(guestMsg.fields, 2), guestId);
    await a.next("chat_message", (m) => str(m.fields, 4) === "dari tamu");

    // Tamu tidak boleh menghapus pesan host; host boleh menghapus pesan tamu.
    b.send("chat_delete", new Writer().str(1, hostMsgId).str(2, "room").buf());
    const forbidden = await b.next("error");
    assert.equal(str(forbidden.fields, 1), "forbidden");
    a.send("chat_delete", new Writer().str(1, guestMsgId).str(2, "room").buf());
    await a.next("chat_deleted", (m) => str(m.fields, 1) === guestMsgId);
    await b.next("chat_deleted", (m) => str(m.fields, 1) === guestMsgId);

    // Slow mode tamu di obrolan ruang.
    b.send("chat_send", new Writer().str(1, "lagi").str(3, "room").buf());
    const slowGuest = await b.next("error");
    assert.equal(str(slowGuest.fields, 1), "slow_mode");

    // 6. Host mengeluarkan tamu (kick_user).
    a.send("kick_user", new Writer().str(1, guestId).str(2, "kicked_by_host").buf());
    const kicked = await b.next("kicked");
    assert.equal(str(kicked.fields, 1), "kicked_by_host");
    await a.next("user_left", (m) => str(m.fields, 1) === guestId);

    // 7. Klien JSON di Obrolan umum: chat.sub -> chat.history, chat.send -> chat.msg + chat_message untuk proto.
    const c = new JsonClient();
    await c.open();
    c.send({ t: "chat.sub", ch: "global" });
    await c.next("welcome");
    const jh = await c.next("chat.history");
    assert.equal(jh.ch, "global");
    assert.ok(Array.isArray(jh.msgs));
    c.send({ t: "chat.send", ch: "global", text: "dari web" });
    const jm = await c.next("chat.msg", (m) => m.text === "dari web");
    assert.equal(jm.ch, "global");
    assert.equal(jm.userName, "guest");
    const bgr = await b.next("chat_message", (m) => str(m.fields, 4) === "dari web");
    assert.equal(str(bgr.fields, 3), "guest");

    // Setelah jeda slow mode host (1 detik), host bisa mengirim lagi di obrolan ruang.
    await new Promise((r) => setTimeout(r, CHAT_ROOM_GAP_MS + 100));
    a.send("chat_send", new Writer().str(1, "pesan proto").str(3, "room").buf());
    const hostSecond = await a.next("chat_message", (m) => str(m.fields, 4) === "pesan proto");
    const hostSecondId = str(hostSecond.fields, 1);

    // 8. Balasan (reply) dan edit pesan di obrolan ruang.
    await new Promise((r) => setTimeout(r, CHAT_ROOM_GAP_MS + 100));
    a.send("chat_send", new Writer().str(1, "balasan proto").str(3, "room").str(4, hostSecondId).buf());
    const replied = await a.next("chat_message", (m) => str(m.fields, 4) === "balasan proto");
    assert.equal(str(replied.fields, 6), hostSecondId);
    assert.equal(str(replied.fields, 7), "Host");
    assert.equal(str(replied.fields, 8), "pesan proto");

    a.send("chat_edit", new Writer().str(1, hostSecondId).str(2, "pesan diedit").str(3, "room").buf());
    const edited = await a.next("chat_edited", (m) => str(m.fields, 1) === hostSecondId);
    assert.equal(str(edited.fields, 2), "pesan diedit");
    assert.ok(num(edited.fields, 3) > 0);

    // 9. Host: ganti nama, pengaturan, kode baru, lalu akhiri ruang.
    a.send("room_settings", new Writer().str(1, "Nama Baru").vint(2, 1).vint(3, 1).vint(4, 0).buf());
    const updated = await a.next("room_updated");
    assert.equal(str(updated.fields, 1), "Nama Baru");
    assert.equal(num(updated.fields, 2), 1);
    assert.equal(num(updated.fields, 3), 1);
    assert.equal(num(updated.fields, 4), 0);

    a.send("room_new_code", new Writer().buf());
    const codeChanged = await a.next("room_code_changed");
    const newCode = str(codeChanged.fields, 1);
    assert.equal(newCode.length, 8);
    assert.notEqual(newCode, code);

    a.send("room_end", new Writer().buf());
    const ended = await a.next("room_ended");
    assert.equal(str(ended.fields, 1), "host");

    a.close(); b.close(); c.close();
}

(async () => {
    const child = spawn(process.execPath, [path.join(__dirname, "live.js")], {
        env: { ...process.env, PORT: String(PORT), ALLOW_ANON: "true" },
        stdio: ["ignore", "pipe", "pipe"],
    });
    let log = "";
    child.stdout.on("data", (d) => { log += d; });
    child.stderr.on("data", (d) => { log += d; });
    let failed = false;
    try {
        await waitHealth();
        await run();
        console.log("server/test.js: OK");
    } catch (err) {
        failed = true;
        console.error("server/test.js: GAGAL:", err && err.stack ? err.stack : err);
        if (log) console.error("--- log server ---\n" + log);
    } finally {
        child.kill();
        setTimeout(() => process.exit(failed ? 1 : 0), 100);
    }
})();
