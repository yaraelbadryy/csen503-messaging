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
- **TCP under both protocols:** WebSocket and HTTP both run on TCP: a reliable, in-order, connection-oriented byte stream, so every line arrives whole and in order (with UDP we would have to rebuild retransmission and ordering ourselves).
- **One connection per phone:** after the TCP 3-way handshake, the phone sends one HTTP request asking to upgrade; the server answers `101 Switching Protocols` and the same TCP connection stays open for all later lines.
- **Many phones at once:** the server's listening socket on port 8081 accepts each phone and creates a new connection socket for it, identified by its 4-tuple (source IP, source port, destination IP, destination port), so 4 phones share one port without mixing.
- **Thread safety:** the WebSocket library serves connections on several threads, so the socket↔user maps are `ConcurrentHashMap`s, a user's socket set is updated with atomic `compute`, and `ChatService` methods are `synchronized`. One user may have several sockets (two devices); every line is sent to all of them.
- **Closed sockets:** a normal close (TCP FIN) calls `onClose`, which removes the socket from the maps and lowers the connection count. A phone that vanishes (airplane mode, out of range) sends no FIN, so a ping/pong heartbeat every 10 s (`setConnectionLostTimeout(10)`) closes it. `send()` catches the exception from a dead socket, and `onError` only prints, so one phone never disrupts the others.
- **Reconnect sync:** the phone remembers the highest `seq` it has. On every reconnect it sends `LOGIN|user|password|lastSeq`; the server registers the socket first, then sends `LOGIN_OK` and every message with `seq > lastSeq`, oldest first, with no manual refresh. Registering first means a message arriving during the sync is delivered live, never lost (a possible second copy is dropped by its `msgId`).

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
- **Push:** the connection stays open, so the server sends each message the moment it is stored: no polling delay and no new request with headers per message.
- **Parsing:** the first field is the type; the line is split with a limit (3 fields for `REGISTER`/`GROUP`, 4 for `LOGIN`/`MSG`) so the text may contain `|`. Missing fields, a non-number `lastSeq` or an unknown type get `ERROR|...`.
- **Rules:** `MSG` and `GROUP` are only accepted after `LOGIN`; the sender is the user logged in on that socket, never a field in the line, so no one can send as someone else.
- **No loss:** the server sends `ACK|msgId|seq` only after the message is saved; the phone keeps the message in its outbox until the ACK and resends it after a reconnect.
- **No duplication:** a resent `msgId` hits `msg_id UNIQUE`, so the stored copy comes back with `isNew = false`; the server ACKs again (so the phone stops resending) but does not deliver again, and the phone ignores a `msgId` it already shows.
- **Delivery:** one copy to every open socket of each recipient (the person, or every group member), sender last (their other devices + the latency test). `GROUP_OK` goes to the creator; other members see the group when its first message arrives.

### 4.2 Protocol 2: HTTP request/response with polling (pull) — Hamza + Mahmoud
| Request (POST, body) | Success reply |
| --- | --- |
| `/register` `user\|password` | 200 `REGISTER_OK` (409 `ERROR\|...` if taken) |
| `/login` `user\|password` | 200 `LOGIN_OK\|users\|groups` (401 if wrong) |
| `/send` `user\|password\|msgId\|to\|text` | 200 `ACK\|msgId\|seq` |
| `/group` `user\|password\|#name\|members` | 200 `GROUP_OK\|#name\|members` |
| `/poll` `user\|password\|sinceSeq` | 200, zero or more `MSG\|...` lines, one per line |
- **Pull:** the phone asks `/poll` every 1 s for messages after its last seq; new messages wait in the database until the next poll (up to about 1 s of delay), while Way 1 pushes them instantly.
- **Methods:** chat requests are POST (data in the body, passwords not in the URL); the web page files are fetched with GET.
- **Status codes:** 200 OK, 400 bad request, 401 wrong password, 404 file not found, 405 not POST, 409 name taken, 500 not saved.
- **Stateless:** the server remembers nobody between requests, so every request repeats `user|password` and is checked again; each request is a new HTTP message with its own headers, so there is more overhead than Way 1's single open connection.
- **Same rules as Way 1:** the sender is the authenticated user; the body is split with a limit so the text keeps `|`; UTF-8 keeps Arabic intact; `/send` ACKs even duplicates.
- **Server:** Java's built-in `HttpServer` with a pool of 8 threads serves several phones at once, and every request is counted in Metrics.

## 5. Additional features — Hamza
### 5.1 User registration + persistent database
-- **What:** users register (username + password) and log in from any phone; users, messages and groups live in one SQLite file, `chat.db`, so nothing is lost when the server restarts.
- **Tables:** `users(username PK, password)`, `messages(seq AUTOINCREMENT, msg_id UNIQUE, sender, recipient, text, sent_at)`, `group_members(group_name, username, PK both)`.
- **Passwords:** never stored in plain text; we store the SHA-256 hash of `user:password`, and login hashes what was typed and compares. The username is included so equal passwords give different hashes.
- **Validation:** usernames cannot contain `| , #` or spaces, and passwords cannot contain `|`, because they would break our line format.
- **No duplication:** `msg_id UNIQUE` makes a resent message fail the insert; the saved copy (same seq) is returned with `isNew = false`, so it is ACKed again but not delivered again.
- **History on any device:** a new device asks with seq 0 (`LOGIN` in Way 1, `/poll` in Way 2) and gets every message the user may see, ordered by seq; a returning device sends its last seq and gets only what it missed.
- **Design decision:** SQLite needs no install (one file), all SQL sits in `Database.java` with `PreparedStatement` (no SQL injection), and `ChatService` methods are `synchronized` because both servers call them from different threads.
- **Known limits:** SHA-256 is fast (real systems use bcrypt or PBKDF2); passwords travel unencrypted (no HTTPS/TLS); the database is one file on one laptop.
### 5.2 Group chat
- **What:** create a group `#name` with members; a message to `#name` reaches every member, and offline members get it exactly once when they come back.
- **How:** the `group_members` table holds the membership; a group exists once it has members, the creator is added automatically, unknown names are skipped, and the name must start with `#`, be unused and contain no `| ,` or space.
- **Design decision:** a group message is stored **once** (recipient = `#team`), not once per member; `recipients()` expands it to the members when delivering (no repeats, sender last), and history finds it with `recipient IN (SELECT group_name FROM group_members WHERE username = ?)`, so non-members never see it.
- **Why `#`:** usernames cannot contain `#`, so the server and the page always know a group from a person, and group messages never appear in 1-to-1 chats.
- **Known limits:** members cannot be added, removed or leave after creation; other members only see a new group when its first message arrives.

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
