# WhatUp: Real-Time Client-Server Messaging System
CSEN503 Introduction to Communication Networks (Dr. Amr Saber), Winter 2026. **Seif:** WebSocket server, Protocol 1, transport. **Yara:** web client, network setup. **Hamza:** database, chat logic, registration, groups, HTTP server (Protocol 2). **Mahmoud:** metrics, HTTP client, latency test, performance.

<!-- This README is printed as our 3-page design document (bullets, single-spaced, 11 pt). Keep it within 3 pages. -->

## 1. Architecture overview — Yara
- **Client–server:** one laptop runs the Java 17 server; each iPhone is a client using a web page in Safari (nothing to install). Port 8080 = HTTP (web page + Protocol 2), port 8081 = WebSocket (Protocol 1).
- **Shared core:** both protocols call the same `ChatService`, which keeps users, messages and groups in one SQLite file (`chat.db`), so a message sent with either protocol reaches everyone.
- **Client (HTML/CSS/JavaScript, no frameworks):** `app.js` (chat logic + Protocol 1), `http.js` (Protocol 2), `perf.js` (latency test). Both transports offer `start()` and `send()`, so the chat logic does not care which protocol is used.
- **Reliability:** each message gets a unique `msgId` and waits in an outbox until the server's `ACK` (resent after a reconnect); a `msgId` already shown is ignored. Chats are filtered by conversation and ordered by the server's `seq`.
- **UI:** WhatsApp-style. On a phone the chat list comes first and a tap opens the chat; on a laptop the list is on the left and the chat in the middle.
- **Stay logged in:** the login is kept in `localStorage` (backup: `window.name`, if Safari blocks storage), so a refresh logs straight back in; Log out clears it. Known limit: the password stays on the phone until Log out.

## 2. Network & link layer — Yara
- **Local network:** the laptop and the 4 iPhones join one iPhone's Personal Hotspot, which is the Wi-Fi access point; campus Wi-Fi often stops devices from reaching each other.
- **Addressing:** the hotspot's DHCP gives every device a private IP in `172.20.10.x` on one subnet (server laptop: `172.20.10.4`); the server prints its IPv4 addresses at start-up and phones open `http://<IP>:8080`.
- **No hard-coded IP:** the page builds the WebSocket address from `location.hostname`, so a new DHCP address still works.
- **Firewall:** Java must be allowed to accept incoming TCP connections on ports 8080 and 8081.

## 3. Transport layer — Seif
- **TCP under both protocols:** a reliable, in-order, connection-oriented byte stream, so every line arrives whole and in order (with UDP we would have to rebuild retransmission and ordering ourselves).
- **One connection per phone:** after the TCP 3-way handshake the phone asks over HTTP to upgrade; the server answers `101 Switching Protocols` and the same connection stays open.
- **Many phones on one port:** each accepted phone gets its own connection socket, identified by its 4-tuple (source IP and port, destination IP and port).
- **Thread safety:** the socket↔user maps are `ConcurrentHashMap`s updated atomically and `ChatService` methods are `synchronized`; a user may have several sockets (devices) and gets every line on all of them.
- **Closed sockets:** `onClose` removes the socket; a phone that vanishes without a FIN (airplane mode) is closed by a 10 s ping/pong heartbeat; a failed send is caught, so one phone never disrupts the others.
- **Reconnect sync:** on every reconnect the phone sends `LOGIN|user|password|lastSeq`; the server registers the socket first, then sends `LOGIN_OK` and every message with `seq > lastSeq`, so a message arriving during the sync is never lost.

## 4. Application layer protocols
Shared rules: one message = one line of `|`-separated fields; the free text is the last field, so it may contain `|`; usernames cannot contain `| , #` or spaces; group names start with `#`; a new line inside a message travels as `\n` (a real `\` as `\\`), so it arrives exactly as typed.

### 4.1 Protocol 1: custom protocol over WebSocket (push) — Seif
| Phone → server | Server → phone |
| --- | --- |
| `REGISTER\|user\|password` | `REGISTER_OK` |
| `LOGIN\|user\|password\|lastSeq` | `LOGIN_OK\|user1,user2,...\|#g1,#g2`, then every missed `MSG` |
| `MSG\|msgId\|to\|text` (`to` = user or `#group`) | `ACK\|msgId\|seq`; recipients get `MSG\|seq\|msgId\|from\|to\|time\|text` |
| `GROUP\|#name\|user1,user2` | `GROUP_OK\|#name\|members` to every online member |
| any wrong line | `ERROR\|reason` |

- **Push:** the connection stays open, so the server sends each message the moment it is stored: no polling delay and no headers per message.
- **Parsing and rules:** a line is split with a limit so the text may contain `|`; `MSG` and `GROUP` need a `LOGIN` first, and the sender is the user logged in on that socket, never a field, so no one can send as someone else.
- **No loss, no duplication:** `ACK` is sent only after the message is saved; a resent `msgId` hits `msg_id UNIQUE`, so it is ACKed again but not delivered again.
- **Delivery:** one copy to every open socket of each recipient (the person, or every group member), sender last.

### 4.2 Protocol 2: HTTP request/response with polling (pull) — Hamza + Mahmoud
| Request (POST, body) | Success reply |
| --- | --- |
| `/register` `user\|password` | 200 `REGISTER_OK` (409 `ERROR\|...` if taken) |
| `/login` `user\|password` | 200 `LOGIN_OK\|users\|groups` (401 if wrong) |
| `/send` `user\|password\|msgId\|to\|text` | 200 `ACK\|msgId\|seq` |
| `/group` `user\|password\|#name\|members` | 200 `GROUP_OK\|#name\|members` |
| `/poll` `user\|password\|sinceSeq` | 200, zero or more `MSG\|...` lines, one per line |

- **Pull:** the phone asks `/poll` every 1 s for messages after its last seq, so a new message waits up to about 1 s; Way 1 pushes it instantly.
- **Methods and status codes:** chat requests are POST (data in the body, passwords not in the URL), page files GET; 200 OK, 400 bad request, 401 wrong password, 404 not found, 405 not POST, 409 name taken, 500 not saved.
- **Stateless:** the server remembers nobody between requests, so every request repeats `user|password`; each request is a new HTTP message with its own headers, so there is more overhead than Way 1.
- **Server:** Java's `HttpServer` with 8 threads serves several phones at once; a Way 2 message is also pushed instantly to Way 1 recipients; page files are sent with `Cache-Control: no-store`, so phones never run an old copy.

## 5. Additional features — Hamza
### 5.1 User registration + persistent database
- **What:** users register and log in from any phone; users, messages and groups live in `chat.db`, so a server restart loses nothing.
- **Tables:** `users(username PK, password)`, `messages(seq AUTOINCREMENT, msg_id UNIQUE, sender, recipient, text, sent_at)`, `group_members(group_name, username, PK both)`.
- **Passwords:** never stored in plain text: we store the SHA-256 hash of `user:password`, so equal passwords give different hashes.
- **Validation:** usernames cannot contain `| , #` or spaces, and passwords cannot contain `|`, because they would break our line format.
- **No duplication:** `msg_id UNIQUE` makes a resend fail the insert; the saved copy (same seq) comes back with `isNew = false`.
- **History on any device:** a new device asks with seq 0 and gets every message it may see, in seq order; a returning device gets only what it missed.
- **Design decision:** SQLite needs no install (one file); all SQL is in `Database.java` with `PreparedStatement` (no SQL injection); `ChatService` is `synchronized` because both servers call it from different threads.
- **Known limits:** SHA-256 is fast (real systems use bcrypt or PBKDF2); no HTTPS/TLS; the database is one file on one laptop.

### 5.2 Group chat
- **What:** a message to `#name` reaches every member; offline members get it exactly once when they come back.
- **How:** `group_members` holds the membership; the creator is added automatically, unknown names are skipped (matched ignoring case), and the name must start with `#`, be unused and contain no `| ,` or space.
- **Design decision:** a group message is stored **once** (recipient `#team`); `recipients()` expands it when delivering (no repeats, sender last), and history finds it with `recipient IN (SELECT group_name FROM group_members WHERE username = ?)`, so non-members never see it.
- **Why `#`:** usernames cannot contain `#`, so a group is never confused with a person and never appears in a 1-to-1 chat.
- **Known limits:** members cannot be added, removed or leave after creation.

## 6. Server metrics — Mahmoud
- Every 5 s the server prints `[METRICS] connected | total | msg/s in, out | KB/s in, out | HTTP req/s`.
- `WsServer` reports each WebSocket connection opening and closing; every line sent or received is counted with its size in bytes; `HttpApi` counts every Way 2 request; rates = count ÷ 5 s.
- Counters are `AtomicInteger`/`AtomicLong`, read and reset in one atomic step (`getAndSet(0)`); a `ScheduledExecutorService` prints on its own thread, so printing never blocks the phones.

## 7. Performance evaluation — Mahmoud
- **Tool:** the "Run latency test" button sends 20 messages, 300 ms apart, to the open chat. Phones' clocks are not synchronised, so the sender times its own copy (send → saved → copy back): network delay both ways + server and database time. Each case was run 3 times on an iPhone; the table shows the average of the 3 runs.
- **Setup:** measured on a home Wi-Fi router (laptop as server, iPhone as client), not the hotspot. Cases: near (~1 m) vs far (another room) from the router (Way 1, chat with self); Way 1 vs Way 2 (near, chat with self); direct (chat with self) vs a group with 3 members online (Way 1).

| Metric | Case A (avg ms) | Case B (avg ms) | Why |
| --- | --- | --- | --- |
| Near vs far | 25.0 | 23.8 | No real difference: one room away the signal was still strong, so Wi-Fi kept its rate; runs vary from about 2 to 48 ms, and the first runs include warm-up (the iPhone's Wi-Fi waking from power saving) |
| Way 1 (WebSocket) vs Way 2 (HTTP polling) | 25.0 | 558.9 | Way 2 is about 22× slower: a message waits for the next poll (every 1 s, so about 500 ms on average) and each poll is a full HTTP request with headers; Way 1 pushes it at once |
| Direct vs group (3 members) | 13.3 | 19.1 | A group message is stored once but sent to every member's sockets with the sender's copy last, so it waits for the others |

## 8. How to run
1. The laptop joins the hotspot; run `Main` from the repo root (IntelliJ or VS Code) and allow Java through the firewall.
2. Phones open `http://<IP printed by the server>:8080` in Safari ("Block All Cookies" off).

**Code:** `server/` (Main, WsServer, ChatService, Database, Message, HttpApi, Metrics) and `client/` (index.html, app.js, http.js, perf.js, style.css).
