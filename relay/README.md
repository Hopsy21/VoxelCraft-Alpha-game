# VoxelSoftworks Relay

The relay lets VoxelCraft players meet over the internet: Wi-Fi, mobile data, other cities.
The host's game (or the VoxelCraft Server app) stays the authority. The relay only pairs the connections
by a room code (`VX-AB12`) and copies the bytes. One small Python 3 file, no extra libraries.

## Run it on Railway (from the phone's browser)

1. Sign in at **railway.com** with GitHub.
2. *New Project → Deploy from GitHub repo* → pick this repository.
3. In the new service: *Settings → Source → Root Directory* = `relay` (it finds `Dockerfile` and `railway.json`).
4. *Settings → Variables*: add `PORT` = `25570`.
5. *Settings → Networking → TCP Proxy*: target port `25570`. Railway shows an address like
   `something.proxy.rlwy.net:12345`.
6. In the game: *Serverovna → Relay* (or *VoxelCraft Server → Settings*): type that whole address with the port.

The logs (*Deployments → View logs*) show `VoxelSoftworks Relay listening on 0.0.0.0:25570`.

## Run it on Oracle Cloud (Always Free)

1. **Create the server**
   - Sign up at cloud.oracle.com (free tier; a card is only used to verify you).
   - *Compute → Instances → Create instance*.
   - Image: **Ubuntu 22.04**. Shape: **VM.Standard.E2.1.Micro** or **Ampere A1** (both are free).
   - Download the SSH key it offers. Click *Create*. Write down the **Public IP address**.
2. **Open the port in Oracle's firewall**
   - On the instance page: *Subnet → Security List → Add Ingress Rules*.
   - Source CIDR `0.0.0.0/0`, IP protocol **TCP**, destination port **25570**.
3. **Connect to the server** (from a computer, or from the phone with Termux / JuiceSSH):
   ```
   ssh -i the-downloaded-key.key ubuntu@<PUBLIC-IP>
   ```
4. **Install the relay** (paste these lines):
   ```
   sudo apt-get update && sudo apt-get install -y python3 curl
   sudo curl -fsSL -o /opt/vx_relay.py https://raw.githubusercontent.com/Hopsy21/VoxelCraft-Alpha-game/master/relay/vx_relay.py
   sudo iptables -I INPUT -p tcp --dport 25570 -j ACCEPT && sudo netfilter-persistent save || true
   sudo tee /etc/systemd/system/vx-relay.service >/dev/null <<'EOF'
   [Unit]
   Description=VoxelSoftworks Relay
   After=network-online.target
   [Service]
   ExecStart=/usr/bin/python3 /opt/vx_relay.py --port 25570
   Restart=always
   User=nobody
   [Install]
   WantedBy=multi-user.target
   EOF
   sudo systemctl daemon-reload && sudo systemctl enable --now vx-relay
   systemctl status vx-relay --no-pager
   ```
   The status shows `active (running)` when the relay is ready.
5. **In the game**: *Serverovna → Relay* (or *VoxelCraft Server → Settings → VoxelSoftworks Relay*):
   type `<PUBLIC-IP>` (port 25570 is the default).

If the repository is private, copy `vx_relay.py` to the server with `scp` instead of `curl`.

## Protocol

| Who | Sends | Gets |
|---|---|---|
| Host (control) | `VXR1 HOST <name>\t<world>` | `ROOM VX-AB12`, then `GUEST <id>` per new player |
| Host (control) | `META <world>\t<players>\t<mode>` (every 5 s) | - |
| Player | `VXR1 JOIN VX-AB12` | `OK <id>` once the host attaches, or `ERR <reason>` |
| Host (per player) | `VXR1 ATTACH VX-AB12 <id>` | `OK`, then both sockets are joined |
| Anyone | `VXR1 LIST` | `ROOMS <n>` + `code\thost\tworld\tplayers\tmode` lines (server list, friends) |

After the first line the game's own packets flow unchanged.
