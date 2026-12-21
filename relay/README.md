# VoxelCraft multiplayer relay

Lehký relay server pro VoxelCraft multiplayer. Běží na Northflanku zdarma
(free projekt, 0,1 vCPU, 256 MB RAM), takže přátelé v Americe, Německu,
Španělsku, Česku i Rusku se můžou připojit přes internet, ne jen přes LAN.

## Jak to funguje

- Protokol: **WebSocket** (wss) přes jeden HTTP port. Proč WebSocket a ne čisté TCP:
  Northflank free služba dává veřejnou HTTPS adresu a WebSocket přes ni projde
  bez dalšího nastavování portů. Čisté TCP/UDP by na free projektu nemuselo
  jít vystavit ven. WebSocket umí posílat i binární data, takže herní zprávy
  můžou zůstat binární.
- Port: server poslouchá na proměnné `PORT`, výchozí **8080**.
  Na Northflanku nastav port služby **8080** a zapni veřejnou adresu (public).
  Northflank před službu dá HTTPS, takže hra se připojuje na `wss://...`
  (šifrovaně), i když uvnitř server běží obyčejné HTTP/WS.
- Místnosti podle kódu:
  - Host vytvoří místnost: připojí se na `wss://ADRESA/?create=1`.
    Server mu pošle JSON `{"type":"welcome","room":"ABC234","playerId":1,"players":1,"host":true}`.
    Kód místnosti (6 znaků) host pošle kamarádovi.
  - Kamarád se připojí: `wss://ADRESA/?room=ABC234`.
    Dostane stejný welcome JSON (host:false) a host dostane
    `{"type":"player-joined",...}`.
  - Po welcome zprávě se každá další zpráva (text i binární) přeposílá
    beze změny všem ostatním hráčům v místnosti. Relay do herních dat
    vůbec nekouká.
  - Při odpojení hráče ostatní dostanou `{"type":"player-left",...}`.
    Když odejdou všichni, místnost zanikne a kód přestane platit.
- Limity: max 8 hráčů v místnosti, max 1000 místností, max velikost zprávy
  256 KiB. Dá se změnit proměnnými `MAX_PLAYERS_PER_ROOM`, `MAX_ROOMS`,
  `MAX_MESSAGE_BYTES`.
- Health endpoint: `GET /health` vrací
  `{"ok":true,"service":"voxelcraft-relay","rooms":0,"players":0}`.
  Na Northflanku ho můžeš nastavit jako health check.
- Žádné závislosti: jen Node.js standardní knihovna, WebSocket je
  implementovaný ručně (RFC 6455). `npm install` není potřeba.

## Nasazení na Northflank krok za krokem

1. Dej tenhle adresář do GitHub repozitáře (třeba `voxelcraft-relay`).
   Stačí soubory `server.js`, `package.json`, `Dockerfile`, `README.md`,
   `.gitignore` (a `test.js` nevadí).
2. Na Northflanku otevři projekt **Default** (tým HoppyHopsy21's Team,
   region US Central) a formulář služby **VoxelSoftworks-system**.
3. Zdroj služby: **Combined (Build and deploy a Git repo)**, vyber repozitář
   z kroku 1. Build přes **Dockerfile** (je v repozitáři).
4. Porty: přidej port **8080**, protokol HTTP, zapni **public** (veřejná
   adresa). Health check můžeš nastavit na `/health`.
5. Zdroje nech free: nf-compute-10 (0,1 vCPU, 256 MB RAM), 1 instance.
6. ⚠️ **Tady bude potřeba platební karta.** Northflank free projekt vyžaduje
   kartu na ověření účtu („Payment method required“, píše, že za free službu
   nebude účtovat). Bez karty tlačítko Create service zůstane neaktivní.
   Kartu zadává jen Míša sám, nikomu ji neposílat.
7. Po vytvoření služby Northflank ukáže veřejnou adresu, třeba
   `https://voxelcraft-relay--neco.code.run`. Ověř v prohlížeči
   `https://ADRESA/health` – musí vrátit `{"ok":true,...}`.
8. Adresu pro hru pak je `wss://ADRESA` (stejná adresa, jen wss místo https).

## Jak se připojí hra

- Host: `wss://ADRESA/?create=1` → přečíst welcome JSON → ukázat hráči kód
  místnosti.
- Hostitel i hosté pak posílají herní zprávy jako WebSocket text/binární
  zprávy a přijímají zprávy od ostatních. Relay zprávu neupravuje.
- Důležité: relay **nerozlišuje, kdo zprávu poslal** – když je v místnosti
  víc než 2 hráči, musí si klient do zprávy sám přidat svoje playerId
  (dostane ho ve welcome JSON). Pro 2 hráče to není potřeba.
- Obě strany musí mít stejnou verzi hry (jako doteď u LAN/relay).

## Text pro IMGMINE / Claude Code

Zkopíruj a pošli:

```
Ahoj, pro VoxelCraft multiplayer máme připravený relay server (Node.js,
WebSocket, místnosti podle kódu), který poběží na Northflanku zdarma.
Potřebuju upravit klienta ve hře, aby ho uměl použít:

1. Připojení: WebSocket na wss://ADRESA (adresu doplním po nasazení).
   - Vytvoření místnosti: wss://ADRESA/?create=1
   - Připojení kódem:    wss://ADRESA/?room=ABC234
2. První zpráva od serveru je JSON:
   {"type":"welcome","room":"ABC234","playerId":1,"players":1,"host":true}
   Kód místnosti ukaž hráči, aby ho mohl poslat kamarádovi.
3. Další JSON zprávy od serveru: player-joined a player-left.
4. Všechny ostatní zprávy jsou herní data od ostatních hráčů, relay je
   přeposílá beze změny (text i binární). Stejně tak zprávy, které hra
   pošle, dostanou všichni ostatní v místnosti.
5. Relay neříká, kdo zprávu poslal. Pokud chceme víc než 2 hráče, přidej
   do herních zpráv vlastní playerId z welcome zprávy.
6. Limity: max 8 hráčů v místnosti, max 256 KiB na zprávu.
7. V menu multiplayeru přidej volby: "Vytvořit místnost (internet)" a
   "Připojit se kódem", vedle stávajícího LAN.

A ještě otázka: jaký protokol a port používá současný VoxelCraft relay
a kde je jeho kód? Pokud by šel použít ten, můžeme ho místo tohohle
nasadit na Northflank. Tenhle nový relay je náhrada, kdyby původní
nešel použít nebo nešel najít.
```

## Lokální spuštění a test

```
node server.js            # port 8080, nebo PORT=18080 node server.js
node test.js              # test dvou klientů (server musí běžet na 18080,
                          # nebo nastav TEST_PORT)
```

Test ověří: /health, vytvoření místnosti, připojení kódem, přeposlání
textové zprávy host → host, binární zprávy host → host a odmítnutí
špatného kódu místnosti.

## Co ještě zbývá

1. Platební karta na ověření Northflank free projektu (zadá Míša).
2. Nasazení služby podle návodu výše a získání veřejné wss adresy.
3. Úprava klienta ve hře podle textu pro IMGMINE / Claude Code.
4. Test naostro: dva telefony, každý na jiné síti (třeba jeden na Wi-Fi,
   druhý na mobilních datech), stejná verze hry.
