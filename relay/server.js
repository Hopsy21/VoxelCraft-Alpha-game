'use strict';
/*
 * VoxelCraft multiplayer relay
 * Node.js standard library only. No npm dependencies.
 *
 * Connect:
 *   wss://<host>/?create=1          -> creates a room, server replies with room code
 *   wss://<host>/?room=ABC234       -> joins an existing room
 *
 * The first message from the server is JSON:
 *   {"type":"welcome","room":"ABC234","playerId":1,"players":1,"host":true}
 * After that, every text/binary message from a player is relayed unchanged
 * to every other player in the same room.
 * Server notices use JSON: player-joined / player-left.
 */
const http = require('http');
const crypto = require('crypto');
const { URL } = require('url');

const PORT = Number(process.env.PORT || 8080);
const MAX_MESSAGE_BYTES = Number(process.env.MAX_MESSAGE_BYTES || 262144); // 256 KiB
const MAX_PLAYERS_PER_ROOM = Number(process.env.MAX_PLAYERS_PER_ROOM || 8);
const MAX_ROOMS = Number(process.env.MAX_ROOMS || 1000);
const ROOM_CODE_ALPHABET = 'ABCDEFGHJKMNPQRSTUVWXYZ23456789'; // no confusing 0/O/1/I/L
const ROOM_CODE_LENGTH = 6;
const WS_GUID = '258EAFA5-E914-47DA-95CA-C5AB0DC85B11';

/** @type {Map<string, Set<object>>} room code -> clients */
const rooms = new Map();
let nextPlayerId = 1;

function makeRoomCode() {
  for (let attempt = 0; attempt < 100; attempt++) {
    let code = '';
    const bytes = crypto.randomBytes(ROOM_CODE_LENGTH);
    for (let i = 0; i < ROOM_CODE_LENGTH; i++) {
      code += ROOM_CODE_ALPHABET[bytes[i] % ROOM_CODE_ALPHABET.length];
    }
    if (!rooms.has(code)) return code;
  }
  return null;
}

function sendFrame(client, opcode, payload) {
  if (client.socket.destroyed) return;
  const data = Buffer.isBuffer(payload) ? payload : Buffer.from(String(payload));
  let header;
  if (data.length < 126) {
    header = Buffer.alloc(2);
    header[1] = data.length;
  } else if (data.length < 65536) {
    header = Buffer.alloc(4);
    header[1] = 126;
    header.writeUInt16BE(data.length, 2);
  } else {
    header = Buffer.alloc(10);
    header[1] = 127;
    header.writeBigUInt64BE(BigInt(data.length), 2);
  }
  header[0] = 0x80 | opcode; // FIN + opcode
  client.socket.write(Buffer.concat([header, data]));
}

function sendJson(client, obj) {
  sendFrame(client, 0x1, JSON.stringify(obj));
}

function broadcast(roomCode, except, opcode, payload) {
  const room = rooms.get(roomCode);
  if (!room) return;
  for (const peer of room) {
    if (peer !== except) sendFrame(peer, opcode, payload);
  }
}

function closeClient(client, code = 1000, reason = '') {
  if (client.closed) return;
  client.closed = true;
  try {
    const reasonBuf = Buffer.from(reason.slice(0, 100));
    const payload = Buffer.alloc(2 + reasonBuf.length);
    payload.writeUInt16BE(code, 0);
    reasonBuf.copy(payload, 2);
    sendFrame(client, 0x8, payload);
  } catch (_) { /* socket may already be gone */ }
  client.socket.end();
  cleanup(client);
}

function cleanup(client) {
  if (client.cleanedUp) return;
  client.cleanedUp = true;
  const room = rooms.get(client.room);
  if (room) {
    room.delete(client);
    if (room.size === 0) {
      rooms.delete(client.room);
    } else {
      broadcast(client.room, client, 0x1, JSON.stringify({
        type: 'player-left', playerId: client.id, players: room.size,
      }));
    }
  }
}

function handleMessage(client, opcode, payload) {
  // Relay game traffic unchanged to everyone else in the room.
  broadcast(client.room, client, opcode, payload);
}

function handleFrame(client, fin, opcode, payload) {
  if (opcode === 0x8) { // close
    closeClient(client, 1000);
    return;
  }
  if (opcode === 0x9) { // ping -> pong
    sendFrame(client, 0xA, payload);
    return;
  }
  if (opcode === 0xA) return; // pong

  if (opcode === 0x1 || opcode === 0x2) { // text / binary
    if (client.fragmentOpcode !== null) {
      closeClient(client, 1002, 'unexpected new message');
      return;
    }
    if (fin) {
      handleMessage(client, opcode, payload);
    } else {
      client.fragmentOpcode = opcode;
      client.fragments = [payload];
      client.fragmentBytes = payload.length;
    }
    return;
  }
  if (opcode === 0x0) { // continuation
    if (client.fragmentOpcode === null) {
      closeClient(client, 1002, 'unexpected continuation');
      return;
    }
    client.fragments.push(payload);
    client.fragmentBytes += payload.length;
    if (client.fragmentBytes > MAX_MESSAGE_BYTES) {
      closeClient(client, 1009, 'message too large');
      return;
    }
    if (fin) {
      const full = Buffer.concat(client.fragments);
      const op = client.fragmentOpcode;
      client.fragmentOpcode = null;
      client.fragments = [];
      client.fragmentBytes = 0;
      handleMessage(client, op, full);
    }
    return;
  }
  closeClient(client, 1002, 'unknown opcode');
}

function processBuffer(client) {
  let buf = client.buffer;
  while (true) {
    if (buf.length < 2) break;
    const b0 = buf[0];
    const b1 = buf[1];
    const fin = (b0 & 0x80) !== 0;
    const opcode = b0 & 0x0f;
    const masked = (b1 & 0x80) !== 0;
    let length = b1 & 0x7f;
    let offset = 2;

    if (length === 126) {
      if (buf.length < offset + 2) break;
      length = buf.readUInt16BE(offset);
      offset += 2;
    } else if (length === 127) {
      if (buf.length < offset + 8) break;
      const big = buf.readBigUInt64BE(offset);
      offset += 8;
      if (big > BigInt(MAX_MESSAGE_BYTES)) {
        closeClient(client, 1009, 'message too large');
        return;
      }
      length = Number(big);
    }

    if (!masked) { // RFC 6455: client frames must be masked
      closeClient(client, 1002, 'unmasked frame');
      return;
    }
    if (length > MAX_MESSAGE_BYTES) {
      closeClient(client, 1009, 'message too large');
      return;
    }
    if (buf.length < offset + 4 + length) break;

    const mask = buf.subarray(offset, offset + 4);
    offset += 4;
    const payload = Buffer.from(buf.subarray(offset, offset + length));
    for (let i = 0; i < payload.length; i++) payload[i] ^= mask[i % 4];
    buf = buf.subarray(offset + length);

    handleFrame(client, fin, opcode, payload);
    if (client.closed) { client.buffer = Buffer.alloc(0); return; }
  }
  client.buffer = buf;
}

const server = http.createServer((req, res) => {
  const url = new URL(req.url, 'http://localhost');
  if (url.pathname === '/health') {
    let players = 0;
    for (const room of rooms.values()) players += room.size;
    res.writeHead(200, { 'Content-Type': 'application/json' });
    res.end(JSON.stringify({ ok: true, service: 'voxelcraft-relay', rooms: rooms.size, players }));
    return;
  }
  if (url.pathname === '/') {
    res.writeHead(200, { 'Content-Type': 'text/plain; charset=utf-8' });
    res.end('VoxelCraft relay bezi. Pripoj se pres WebSocket: /?create=1 nebo /?room=KOD\n');
    return;
  }
  res.writeHead(404, { 'Content-Type': 'text/plain' });
  res.end('not found\n');
});

server.on('upgrade', (req, socket) => {
  const key = req.headers['sec-websocket-key'];
  if (!key || String(req.headers.upgrade || '').toLowerCase() !== 'websocket') {
    socket.write('HTTP/1.1 400 Bad Request\r\n\r\n');
    socket.destroy();
    return;
  }

  const url = new URL(req.url, 'http://localhost');
  const wantsCreate = url.searchParams.get('create') === '1';
  let roomCode = (url.searchParams.get('room') || '').toUpperCase().trim();

  if (wantsCreate) {
    if (rooms.size >= MAX_ROOMS) {
      socket.write('HTTP/1.1 503 Service Unavailable\r\n\r\n');
      socket.destroy();
      return;
    }
    roomCode = makeRoomCode();
    if (!roomCode) {
      socket.write('HTTP/1.1 503 Service Unavailable\r\n\r\n');
      socket.destroy();
      return;
    }
    rooms.set(roomCode, new Set());
  } else {
    if (!roomCode || !rooms.has(roomCode)) {
      socket.write('HTTP/1.1 404 Not Found\r\nContent-Type: text/plain\r\n\r\nroom not found\n');
      socket.destroy();
      return;
    }
    if (rooms.get(roomCode).size >= MAX_PLAYERS_PER_ROOM) {
      socket.write('HTTP/1.1 403 Forbidden\r\nContent-Type: text/plain\r\n\r\nroom full\n');
      socket.destroy();
      return;
    }
  }

  const accept = crypto.createHash('sha1').update(key + WS_GUID).digest('base64');
  socket.write(
    'HTTP/1.1 101 Switching Protocols\r\n' +
    'Upgrade: websocket\r\n' +
    'Connection: Upgrade\r\n' +
    `Sec-WebSocket-Accept: ${accept}\r\n\r\n`
  );
  socket.setNoDelay(true);

  const room = rooms.get(roomCode);
  const client = {
    id: nextPlayerId++,
    room: roomCode,
    socket,
    buffer: Buffer.alloc(0),
    fragmentOpcode: null,
    fragments: [],
    fragmentBytes: 0,
    closed: false,
    cleanedUp: false,
    isHost: room.size === 0,
  };
  room.add(client);

  sendJson(client, {
    type: 'welcome',
    room: roomCode,
    playerId: client.id,
    players: room.size,
    host: client.isHost,
  });
  broadcast(roomCode, client, 0x1, JSON.stringify({
    type: 'player-joined', playerId: client.id, players: room.size,
  }));

  socket.on('data', (chunk) => {
    client.buffer = Buffer.concat([client.buffer, chunk]);
    processBuffer(client);
  });
  socket.on('close', () => cleanup(client));
  socket.on('error', () => cleanup(client));
});

server.listen(PORT, '0.0.0.0', () => {
  console.log(`voxelcraft-relay listening on port ${PORT}`);
});
