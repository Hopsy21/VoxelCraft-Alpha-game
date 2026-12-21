#!/usr/bin/env python3
"""VoxelSoftworks Relay - lets VoxelCraft players meet over the internet (Wi-Fi, mobile data, anywhere).

The host's game stays the authority; the relay only pairs connections and copies bytes between them.
Protocol (one text line first, then the game's own packets flow untouched):
  host control:  "VXR1 HOST <name>\t<world>"      -> "ROOM <code>"; later "GUEST <id>" per new player
                 "META <world>\t<players>\t<mode>" (any time), "PING" -> "PONG"
  player:        "VXR1 JOIN <code>"               -> waits until the host attaches, then "OK <id>"
  host, per id:  "VXR1 ATTACH <code> <id>"        -> "OK", then the two sockets are joined
  list:          "VXR1 LIST"                      -> "ROOMS <n>" and n lines "<code>\t<name>\t<world>\t<players>\t<mode>"
Run:  python3 vx_relay.py --port 25570
"""
import argparse, asyncio, logging, random, string, time

ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
MAX_ROOMS, MAX_GUESTS, LINE_MAX, HANDSHAKE_TIMEOUT, ATTACH_TIMEOUT = 500, 16, 300, 15, 20


class Room:
    def __init__(self, code, ctl, name, world):
        self.code, self.ctl, self.name, self.world = code, ctl, name, world
        self.players, self.mode, self.next_id = 1, 0, 1
        self.waiting = {}  # guest id -> future resolved with the host's attach (reader, writer)
        self.created = time.time()


rooms = {}
log = logging.getLogger("vx-relay")


def clean(text, n=40):
    return "".join(c for c in text if c.isprintable() and c not in "\t\r\n")[:n]


async def read_line(reader, timeout=HANDSHAKE_TIMEOUT):
    line = await asyncio.wait_for(reader.readline(), timeout)
    if not line or len(line) > LINE_MAX:
        raise ConnectionError("bad line")
    return line.decode("utf-8", "replace").rstrip("\r\n")


async def send(writer, text):
    writer.write((text + "\n").encode("utf-8"))
    await writer.drain()


async def pipe(src, dst):
    try:
        while data := await src.read(65536):
            dst.write(data)
            await dst.drain()
    except (ConnectionError, asyncio.CancelledError, OSError):
        pass
    finally:
        try:
            dst.close()
        except Exception:
            pass


async def join_sockets(a_r, a_w, b_r, b_w):
    await asyncio.gather(pipe(a_r, b_w), pipe(b_r, a_w))


def new_code():
    while True:
        code = "VX-" + "".join(random.choice(ALPHABET) for _ in range(4))
        if code not in rooms:
            return code


async def handle(reader, writer):
    peer = writer.get_extra_info("peername")
    try:
        first = await read_line(reader)
        parts = first.split(" ", 2)
        if len(parts) < 2 or parts[0] != "VXR1":
            await send(writer, "ERR Neznámý protokol")
            return
        cmd = parts[1]
        if cmd == "LIST":
            listed = [r for r in rooms.values()][:100]
            await send(writer, f"ROOMS {len(listed)}")
            for r in listed:
                await send(writer, f"{r.code}\t{r.name}\t{r.world}\t{r.players}\t{r.mode}")
            return
        if cmd == "HOST":
            if len(rooms) >= MAX_ROOMS:
                await send(writer, "ERR Relay je plný, zkus to později")
                return
            name, _, world = (parts[2] if len(parts) > 2 else "").partition("\t")
            room = Room(new_code(), writer, clean(name, 24) or "Hráč", clean(world) or "Svět")
            rooms[room.code] = room
            log.info("room %s opened by %s (%s)", room.code, room.name, peer)
            await send(writer, f"ROOM {room.code}")
            try:
                while True:
                    line = await asyncio.wait_for(reader.readline(), 120)
                    if not line:
                        break
                    text = line.decode("utf-8", "replace").rstrip("\r\n")
                    if text == "PING":
                        await send(writer, "PONG")
                    elif text.startswith("META "):
                        f = text[5:].split("\t")
                        if len(f) >= 3:
                            room.world = clean(f[0]) or room.world
                            room.players = max(0, min(99, int(f[1]) if f[1].isdigit() else room.players))
                            room.mode = int(f[2]) if f[2].isdigit() else room.mode
            except (asyncio.TimeoutError, ConnectionError, OSError):
                pass
            finally:
                rooms.pop(room.code, None)
                for fut in room.waiting.values():
                    if not fut.done():
                        fut.set_exception(ConnectionError("host left"))
                log.info("room %s closed", room.code)
            return
        if cmd == "JOIN":
            code = (parts[2] if len(parts) > 2 else "").strip().upper()
            if not code.startswith("VX-"):
                code = "VX-" + code
            room = rooms.get(code)
            if room is None:
                await send(writer, "ERR Místnost neexistuje nebo hostitel odešel")
                return
            if len(room.waiting) >= MAX_GUESTS:
                await send(writer, "ERR Místnost je plná")
                return
            gid = room.next_id
            room.next_id += 1
            fut = asyncio.get_running_loop().create_future()
            room.waiting[gid] = fut
            try:
                await send(room.ctl, f"GUEST {gid}")
                host_r, host_w = await asyncio.wait_for(fut, ATTACH_TIMEOUT)
            except (asyncio.TimeoutError, ConnectionError, OSError):
                await send(writer, "ERR Hostitel neodpovídá")
                return
            finally:
                room.waiting.pop(gid, None)
            await send(writer, f"OK {gid}")
            await send(host_w, "OK")
            log.info("player %d joined room %s", gid, code)
            await join_sockets(reader, writer, host_r, host_w)
            return
        if cmd == "ATTACH":
            f = (parts[2] if len(parts) > 2 else "").split()
            room = rooms.get(f[0].upper()) if f else None
            gid = int(f[1]) if len(f) > 1 and f[1].isdigit() else -1
            fut = room.waiting.get(gid) if room else None
            if fut is None or fut.done():
                await send(writer, "ERR Neznámý hráč")
                return
            fut.set_result((reader, writer))
            # The JOIN handler now owns this socket: keep it open until the pipes end.
            await writer.wait_closed()
            return
        await send(writer, "ERR Neznámý příkaz")
    except (asyncio.TimeoutError, ConnectionError, OSError, ValueError):
        pass
    finally:
        if not writer.is_closing():
            writer.close()


async def main():
    ap = argparse.ArgumentParser(description="VoxelSoftworks Relay")
    ap.add_argument("--port", type=int, default=25570)
    ap.add_argument("--host", default="0.0.0.0")
    a = ap.parse_args()
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(message)s")
    server = await asyncio.start_server(handle, a.host, a.port)
    log.info("VoxelSoftworks Relay listening on %s:%d", a.host, a.port)
    async with server:
        await server.serve_forever()


if __name__ == "__main__":
    asyncio.run(main())
