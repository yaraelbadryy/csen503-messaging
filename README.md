# Real-Time Client-Server Messaging System
CSEN503 — Introduction to Communication Networks (Dr. Amr Saber), Winter 2026

| Member | Part |
| --- | --- |
| Seif | WebSocket server + Protocol 1, transport-layer reliability |
| Yara | Web client (UI, reconnect, no loss/dup), network setup, report editing |
| Hamza | Database, chat logic, registration, group chat, HTTP server (Protocol 2) |
| Mahmoud | Server metrics, HTTP client (Protocol 2), latency test, styling, performance evaluation |

<!-- This README is printed as our 3-page design document: bullets only, single-spaced, font 11–12.
     Each member replaces the TODOs in their own section with short bullets in their own words. -->

## 1. Architecture overview — Yara
- **Client–server model:** one Windows laptop runs the server; each member's iPhone is a client using a mobile web page in Safari (nothing to install).
- **Server (Java 17), two ports:** 8080 = HTTP (sends the web page + Protocol 2), 8081 = WebSocket (Protocol 1).
- **Shared core:** both protocols call the same `ChatService`, which stores users, messages and groups in one SQLite file (`chat.db`), so a message sent with either protocol reaches everyone.
- **Client (HTML/CSS/JavaScript, no frameworks):** `index.html` (screens), `app.js` (chat logic + Protocol 1), `http.js` (Protocol 2), `perf.js` (latency test), `style.css`.
- **Same logic for both protocols:** the page works with protocol lines; the Way 1 and Way 2 transports both offer `start()` and `send()`, so the chat logic doesn't care which one is used.
- **Reliability on the client:** each message gets a unique `msgId`; it waits in an outbox until the server's `ACK` and is resent after a reconnect; a `msgId` already shown is ignored.
- **Distinct chat logs:** messages are filtered by conversation (a person or a `#group`) and ordered by the server's `seq`.
## 2. Network & link layer — Yara
- **Local network:** the laptop and the 4 iPhones join one iPhone's Personal Hotspot (Wi-Fi); the hotspot is the access point.
- **Why a hotspot:** campus Wi-Fi often stops devices from reaching each other; a hotspot gives us one network we control.
- **Addressing:** the hotspot's DHCP gives every device a private IP in `172.20.10.x` (the server laptop got `172.20.10.4`); all devices are on the same subnet, so traffic stays inside the local network.
- **Finding the server:** at start-up the server prints its IPv4 addresses (skipping loopback); phones open `http://<that IP>:8080`.
- **No hard-coded IP:** the page builds the WebSocket address from the address the phone typed (`location.hostname`), so it still works if DHCP gives the laptop a different IP.
- **Firewall:** Windows Firewall must allow Java to accept incoming connections (TCP ports 8080 and 8081), or the phones can't connect.

## 3. Transport layer — Seif
- TODO: TCP underneath WebSocket and HTTP (why TCP: reliable, in-order)
- TODO: many simultaneous connections (one socket per phone, 4-tuple), thread safety
- TODO: closed sockets: onClose/onError, safe send, ping/pong heartbeat
- TODO: reconnect sync with lastSeq

## 4. Application layer protocols
Shared rules: one message = one line of fields separated by `|`; the free text is always the last field (so it may contain `|`);
usernames cannot contain `| , #` or spaces; group names start with `#`; text has no newlines (single-line input).

### 4.1 Protocol 1: custom protocol over WebSocket (push) — Seif
| Direction | Line | Meaning |
| --- | --- | --- |
| C→S | `REGISTER\|user\|password` | create account |
| C→S | `LOGIN\|user\|password\|lastSeq` | log in; server then sends every message with seq > lastSeq |
| C→S | `MSG\|msgId\|to\|text` | send to a user or `#group` (sender = logged-in user) |
| C→S | `GROUP\|#name\|user1,user2` | create group (creator added automatically) |
| S→C | `REGISTER_OK` | |
| S→C | `LOGIN_OK\|user1,user2,...\|#g1,#g2` | all users, my groups |
| S→C | `MSG\|seq\|msgId\|from\|to\|time\|text` | a delivered or missed message |
| S→C | `ACK\|msgId\|seq` | server stored msgId (sent even for a duplicate resend) |
| S→C | `GROUP_OK\|#name\|members` | group created |
| S→C | `ERROR\|reason` | any failure |
- TODO: why push over a persistent connection; how no loss (ACK + outbox resend) and no duplication (msgId) work

### 4.2 Protocol 2: HTTP request/response with polling (pull) — Hamza + Mahmoud
| Request (POST, body) | Success reply |
| --- | --- |
| `/register` `user\|password` | 200 `REGISTER_OK` (409 `ERROR\|...` if taken) |
| `/login` `user\|password` | 200 `LOGIN_OK\|users\|groups` (401 if wrong) |
| `/send` `user\|password\|msgId\|to\|text` | 200 `ACK\|msgId\|seq` |
| `/group` `user\|password\|#name\|members` | 200 `GROUP_OK\|#name\|members` |
| `/poll` `user\|password\|sinceSeq` | 200, zero or more `MSG\|...` lines, one per line |
- TODO: client polls every 1 s; HTTP methods + status codes; difference from Protocol 1 (pull vs push, new request each time, headers)

## 5. Additional features — Hamza
### 5.1 User registration + persistent database
- TODO: SQLite tables: users(username, password), messages(seq, msg_id UNIQUE, sender, recipient, text, sent_at), group_members(group_name, username)
- TODO: full history on any device = LOGIN with lastSeq 0
### 5.2 Group chat
- TODO: `#name` recipients, membership table, server sends one copy per member

## 6. Server metrics — Mahmoud
- Every 5 s the server prints one line: `[METRICS] connected | total | msg/s in, out | KB/s in, out | HTTP req/s`
- Connections: WsServer calls `connectionOpened()` / `connectionClosed()` when a phone's WebSocket (TCP) connection opens or closes; `connected` = open now, `total` = since server start
- Throughput: every line received or sent is counted with its size in bytes; rate = count in the interval ÷ 5 s (KB/s = bytes ÷ 1024 ÷ 5); HttpApi counts every Way 2 request
- Thread safety: each connection runs on its own thread, so all counters are `AtomicInteger`/`AtomicLong`; per-interval counters are read and reset in one atomic step (`getAndSet(0)`) so no message is missed
- A `ScheduledExecutorService` prints on its own background thread, so printing never blocks serving phones

## 7. Performance evaluation — Mahmoud
- Tool: "Run latency test" button (perf.js) sends 20 messages, 300 ms apart, to the open chat
- One clock: phones' clocks are not synchronised, so the sender times its own copy (send → server stores it → copy comes back); this includes network delay both ways + server and database processing
- Each case run 3 times; table shows the average of the 3 runs
- Cases: near (~1 m) vs far (~10 m) from the hotspot (Way 1, chat with self); Way 1 vs Way 2 (chat with self); direct message vs `#team` with all 4 online (Way 1)

| Metric | Case A (avg ms) | Case B (avg ms) | Why |
| --- | --- | --- | --- |
| Network conditions: near vs far | | | |
| Protocols: WebSocket vs HTTP polling | | | |
| Feature: direct vs group (4 members) | | | |

## 8. How to run
1. Laptop joins the iPhone hotspot. Open the repo in IntelliJ, run `Main` (working directory = repo root).
2. Allow Java through the Windows firewall when asked.
3. Phones open `http://<IP printed by the server>:8080`.

```
csen503-messaging/
  server/   Main, WsServer, ChatService, Database, Message, HttpApi, Metrics (Java)
  client/   index.html, app.js, http.js, perf.js, style.css
```
