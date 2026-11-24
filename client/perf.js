// Owner: Mahmoud
// Latency test for the performance evaluation.
// Sends N messages to the open conversation and times how long each takes to come back through the server.
// Phones' clocks are not synchronized, so we use ONE clock: the sender times its own copy
// (sender -> server -> recipients; the server sends the sender's copy last).
// 1-to-1 test: open the chat with yourself. Group test: open #team.

const Perf = {
    sentAt: new Map(),   // msgId -> performance.now() when sent
    results: [],         // latencies in ms
    expected: 0,

    run(n = 20) {
        // TODO: reset sentAt/results; expected = n;
        //       every 300 ms: id = sendChat(state.current, `perf ${i}`); this.sentAt.set(id, performance.now());
    },

    /** Called by app.js for every NEW message received. */
    onMessage(msg) {
        // TODO: if sentAt has msg.msgId: results.push(now - sentAt); when results.length === expected -> showResult()
    },

    showResult() {
        // TODO: write average / min / max (ms) and the protocol used into #perfResult
    },
};
